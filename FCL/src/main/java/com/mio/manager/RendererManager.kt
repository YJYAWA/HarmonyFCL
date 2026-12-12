package com.mio.manager

import android.content.Context
import com.mio.data.Renderer
import com.mio.plugin.DriverPlugin
import com.tungsten.fcl.FCLApp
import com.tungsten.fcl.R
import java.io.File

/**
 * 内置渲染器表。
 *
 * ⚠️ **本 fork 只提供三个渲染器：MobileGlues、MobileGL、Krypton Wrapper。**
 * GL4ES / VGPU / Zink / VirGL / Freedreno 以及**第三方渲染器插件**都已移除
 * （2026-11 起，见 README 的第 16 项改动）。原因是这三档已经按 MC 版本无缝覆盖全部版本，
 * 多出来的那些只会让用户选到一个跑不起来的渲染器：
 *
 * | MC 版本 | 渲染器 |
 * | --- | --- |
 * | 1.17.1 及更早 | Krypton Wrapper |
 * | 1.18 ~ 26.2 | MobileGlues |
 * | >= 26.3 | MobileGL |
 *
 * 实际选择由 [com.mio.autofix.InstanceAutoFix.rendererFor] 强制决定，用户手选会被覆盖。
 *
 * 注意 `ProcessService` 里还有一份 **Holy-GL4ES** 的 `Renderer` 对象，那是给
 * Forge/NeoForge 安装器进程用的（`launchAPIInstaller`，`render=false`），
 * **不是**用户可选渲染器，所以 `Renderer.ID_GL4ES` 常量仍保留。
 */
object RendererManager {
    /** MobileGL 的 .so 名。[RENDERER_MOBILEGL] 与 [canUseMobileGL] 共用，避免两处写歪。 */
    private const val MOBILEGL_LIB = "libMobileGL.so"

    lateinit var RENDERER_MOBILEGLUES: Renderer
    lateinit var RENDERER_MOBILEGL: Renderer
    lateinit var RENDERER_NGGL4ES: Renderer

    /**
     * 内部用的 GL4ES：**不进 [rendererList]、用户选不到**。
     * 只给安装器 / Jar 执行器这类"要跑个 GL 程序但不是玩游戏"的进程用
     * （`JarExecutorHelper` / `JarExecutorLauncher`；`ProcessService` 另有自己的一份同名对象）。
     */
    lateinit var INTERNAL_GL4ES: Renderer

    private var isInit = false

    @JvmStatic
    val rendererList: MutableList<Renderer> = mutableListOf()
        get() {
            if (!isInit) {
                init(FCLApp.getAppContext())
            }
            return field
        }

    fun init(context: Context) {
        if (isInit) return
        isInit = true
        rendererList.clear()

        INTERNAL_GL4ES = Renderer(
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
        )

        RENDERER_NGGL4ES = Renderer(
            "Krypton Wrapper",
            context.getString(R.string.settings_fcl_renderer_nggl4es),
            "libng_gl4es.so",
            "libEGL.so",
            "",
            null,
            null,
            Renderer.ID_NGGL4ES,
            "",
            "26.3-snapshot-3",
            displayMaxMCver = "26.2"
        )

        RENDERER_MOBILEGLUES = Renderer(
            "MobileGlues",
            context.getString(R.string.settings_fcl_renderer_mobileglues),
            "libmobileglues.so",
            "libmobileglues.so",
            "",
            null,
            null,
            Renderer.ID_MOBILEGLUES,
            // 下界 1.18：1.17.1 及更早一律 Krypton Wrapper
            "1.18",
            ""
        )

        // MobileGL：26.3 起顶掉 MobileGlues —— 26.3 的 OpenGL 路径改用 ShaderC 编译
        // shader，MobileGlues 在这个区间会过 Mojang logo 后黑屏。
        // minMCver 是 26.3：`LauncherHelper.checkRenderer` 拿它做上下界判断，
        // 低于它的版本留着这个渲染器会**每次启动弹一个不可取消的对话框**，
        // 所以 `InstanceAutoFix` 必须保证 <26.3 的实例不会留着 MobileGL。
        RENDERER_MOBILEGL = Renderer(
            "MobileGL",
            context.getString(R.string.settings_fcl_renderer_mobilegl),
            MOBILEGL_LIB,
            MOBILEGL_LIB,
            "",
            null,
            null,
            Renderer.ID_MOBILEGL,
            "26.3",
            ""
        )

        addRenderer()
        DriverPlugin.init(context)
    }

    private fun addRenderer() {
        rendererList.add(RENDERER_MOBILEGLUES)
        // 本包里没有 libMobileGL.so 时（32 位包）不注册：列出来只会让用户选到一个
        // 加载不起来的渲染器。不注册的话 getRenderer 会静默回落 Krypton Wrapper。
        if (canUseMobileGL()) rendererList.add(RENDERER_MOBILEGL)
        rendererList.add(RENDERER_NGGL4ES)
    }

    fun refresh(context: Context) {
        rendererList.clear()
        addRenderer()
    }

    /**
     * 本进程能不能用 MobileGL —— 也就是"这个 APK 里到底有没有那个 .so"。
     *
     * ⚠️ **不要改用 `Build.SUPPORTED_ABIS` 判。** 那是**设备级**的：64 位设备上装 32 位包
     * （`-Darch=arm64,arm` 出的那个 arm 包），它照样含 `arm64-v8a`，可包里没有
     * libMobileGL.so —— 选中它照样是加载失败。这里要回答的是包的问题，不是设备的问题。
     *
     * `nativeLibraryDir` 是**本进程**实际加载 .so 的目录。本工程
     * `useLegacyPackaging = true`（`FCL/build.gradle.kts`）意味着安装时 .so 会被解到
     * 那里，所以查文件存不存在是准的。若将来改成 `extractNativeLibs = false`，.so 会留在
     * APK 里、这个目录下什么都没有，本判据会**退化成永远 false**（表现是 26.3 实例静默留在
     * MobileGlues 上黑屏）—— 那时得换别的办法，但仍然不能退回按 ABI 判。
     *
     * 单测环境里拿不到 Context，`getAppContext()` 会失败，按不可用处理。
     */
    @JvmStatic
    fun canUseMobileGL(): Boolean = runCatching {
        File(FCLApp.getAppContext().applicationInfo.nativeLibraryDir, MOBILEGL_LIB).exists()
    }.getOrDefault(false)

    /** 按 id 查渲染器，查不到返回 null（与 [getRenderer] 的兜底语义不同，供"覆盖是否仍有效"这类判定用） */
    @JvmStatic
    fun findRenderer(id: String): Renderer? = rendererList.find { it.id == id }

    @JvmStatic
    fun getRenderer(id: String): Renderer {
        return rendererList.find { it.id == id } ?: RENDERER_NGGL4ES
    }

}
