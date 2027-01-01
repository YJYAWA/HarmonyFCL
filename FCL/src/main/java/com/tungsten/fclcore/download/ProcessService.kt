package com.tungsten.fclcore.download

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.os.postDelayed
import com.mio.data.Renderer
import com.tungsten.fcl.BuildConfig
import com.tungsten.fcl.R
import com.tungsten.fclauncher.FCLConfig
import com.tungsten.fclauncher.FCLauncher
import com.tungsten.fclauncher.bridge.FCLBridgeCallback
import com.tungsten.fclauncher.utils.FCLPath
import com.tungsten.fclcore.util.Logging
import com.tungsten.fclcore.util.io.FileUtils
import java.io.File
import java.io.IOException
import java.util.logging.Level
import kotlin.concurrent.thread

class ProcessService : Service() {
    /** 当前运行的会话 ID，决定退出码与启动标记的文件名 */
    private var session: String = ""

    /**
     * 是否真的运行在独立的 :jvm 进程里。卓易通等容器可能忽略 android:process、把本服务并进主进程：
     * 此时绝不能 killProcess(myPid())（会把整个启动器连同 UI 杀掉），改用 stopSelf。
     */
    private var dedicatedProcess: Boolean = true

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        dedicatedProcess = isDedicatedProcess()
        createNotificationChannel()
        startForeground(1, buildNotification())
        FCLPath.loadPaths(this)
        val command = intent.extras!!.getStringArray("command")
        val java = intent.extras!!.getInt("java")
        // 会话 ID：主进程每次运行生成，退出码与启动标记文件名以其结尾，
        // 保证取消后重试等并发场景下新旧运行互不覆盖
        session = intent.extras!!.getString(InstallerProcessRunner.EXTRA_SESSION) ?: ""
        Logging.LOG.info(
            "Installer process service started, java: $java, command: ${
                command?.joinToString(
                    " "
                )?.take(200)
            }"
        )
        // 记录启动标记，供主进程确认安装器服务已启动
        try {
            FileUtils.writeText(
                File(applicationContext.cacheDir, InstallerProcessRunner.STARTED_FILE_PREFIX + session + ".txt"),
                Process.myPid().toString()
            )
        } catch (e: IOException) {
            Logging.LOG.log(Level.WARNING, "Can't write installer started marker", e)
        }
        val jre = "jre$java"
        val config = FCLConfig(
            applicationContext,
            Environment.getExternalStorageDirectory().absolutePath + "/FCL/log",
            applicationContext.getDir("runtime", 0).absolutePath + "/java/" + jre,
            applicationContext.cacheDir.toString() + "/fclauncher",
            Renderer(
                "Holy-GL4ES",
                "",
                "libgl4es_114.so",
                "libEGL.so",
                "",
                null,
                null,
                Renderer.ID_GL4ES,
                "",
                ""
            ),
            command ?: emptyArray()
        )
        startProcess(config)
        return START_NOT_STICKY
    }

    private var firstLog = true

    /** 是否已通过 onExit 写入退出码，供守护线程判断 JVM 是否异常终止 */
    @Volatile
    private var exitCodeWritten = false

    private fun isDedicatedProcess(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
        val name = try {
            Application.getProcessName()
        } catch (e: Throwable) {
            null
        }
        return name == null || name.endsWith(":jvm")
    }

    /** 结束安装器服务：独立 :jvm 进程直接自杀以尽快回收；被合并进主进程时只停服务，不能杀主进程 */
    private fun finishService() {
        try {
            stopForeground(true)
        } catch (e: Throwable) {
            // ignore
        }
        if (dedicatedProcess) {
            Process.killProcess(Process.myPid())
        } else {
            stopSelf()
        }
    }

    fun startProcess(config: FCLConfig) {
        // launchAPIInstaller 抛出即进程内异常：不能任其顶出 onStartCommand 崩掉 :jvm，
        // 否则连续两次安装尝试就会被 AMS 标记 bad process，后续启动直接被拒绝
        val bridge = try {
            FCLauncher.launchAPIInstaller(config)
        } catch (e: Throwable) {
            Logging.LOG.log(Level.WARNING, "Installer JVM failed to launch", e)
            writeExitCode(-1)
            finishService()
            return
        }
        val callback: FCLBridgeCallback = object : FCLBridgeCallback {
            override fun onCursorModeChange(mode: Int) {
                // Ignore
            }

            override fun onLog(log: String?) {
                if (BuildConfig.DEBUG) {
                    Log.d("FCL Debug", log.toString())
                }
                try {
                    if (firstLog) {
                        FileUtils.writeText(File(bridge.logPath), log)
                        firstLog = false
                    } else {
                        FileUtils.writeTextWithAppendMode(File(bridge.logPath), log)
                    }
                } catch (e: IOException) {
                    Logging.LOG.log(Level.WARNING, "Can't log game log to target file", e.message)
                }
            }

            override fun onExit(code: Int) {
                exitCodeWritten = true
                writeExitCode(code)
                // 独立 :jvm 进程：写完退出码后立即自杀，进程必须马上回收，否则下一个 startForegroundService
                // 会被系统分发给本进程里存活的 service 实例（而非新建进程），延迟自杀还会误杀复用后的新任务。
                // 不能调 stopSelf()：其 stop 请求可能与主进程的下一个 start 请求在系统侧乱序。
                // 若容器把服务并进了主进程，则只能停服务，绝不能杀主进程。
                if (dedicatedProcess) {
                    Process.killProcess(Process.myPid())
                } else {
                    stopForeground(true)
                    stopSelf()
                }
            }
        }
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed(1000) {
            try {
                bridge.execute(null, callback)
            } catch (e: Throwable) {
                Logging.LOG.log(Level.WARNING, "Installer JVM failed to start", e)
                writeExitCode(-1)
                finishService()
                return@postDelayed
            }
            // 安装器 JVM 在 bridge 的 launch 线程上运行；该线程结束而退出码尚未写入时，
            // 说明 JVM 异常终止（FCLauncher 启动失败只 printStackTrace），补写退出码避免主进程干等
            thread {
                try {
                    bridge.thread?.join()
                } catch (e: InterruptedException) {
                    // ignore
                }
                if (!exitCodeWritten) {
                    Logging.LOG.warning("Installer JVM terminated unexpectedly, writing exit code -1")
                    writeExitCode(-1)
                    // 随后结束服务（独立进程直接自杀），避免 :jvm 残留被下一个 startForegroundService 复用
                    finishService()
                }
            }
        }
    }

    private fun writeExitCode(code: Int) {
        try {
            val cacheDir = applicationContext.cacheDir
            val exitCodeFile = File(cacheDir, InstallerProcessRunner.EXIT_CODE_FILE_PREFIX + session + ".txt")
            // 先写临时文件再改名，保证主进程读到的退出码文件内容完整
            val tmp = File(cacheDir, InstallerProcessRunner.EXIT_CODE_FILE_PREFIX + session + ".txt.tmp")
            FileUtils.writeText(tmp, code.toString())
            if (!tmp.renameTo(exitCodeFile)) {
                FileUtils.writeText(exitCodeFile, code.toString())
            }
        } catch (e: IOException) {
            Logging.LOG.log(Level.WARNING, "Can't write installer exit code file", e)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (dedicatedProcess) {
            Process.killProcess(Process.myPid())
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            "fcl_process",
            "FCL Process",
            NotificationManager.IMPORTANCE_HIGH
        )
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, "fcl_process")
            .setContentTitle(getString(R.string.notification_title))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }
}
