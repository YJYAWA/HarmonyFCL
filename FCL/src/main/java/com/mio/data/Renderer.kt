package com.mio.data

data class Renderer(
    val name: String,
    val des: String,
    val glName: String,
    val eglName: String,
    val path: String,
    val boatEnv: List<String>?,
    val pojavEnv: List<String>?,
    val id: String,
    val minMCver: String = "",
    val maxMCver: String = "",
    /** v2 插件渲染器的 POJAV_RENDERER 值；内置与 v1 插件渲染器为空串（不设置该环境变量） */
    val pojavRendererId: String = "",
    /** 来源显示名（插件应用名）；内置渲染器为空串 */
    val source: String = "",
    /** 展示用最大兼容版本，空串回落 maxMCver；兼容性判断始终用 maxMCver */
    val displayMaxMCver: String = ""
) {
    companion object {
        /**
         * GL4ES。**不再是可选渲染器**：只给 `ProcessService` 里那份 Holy-GL4ES
         * （Forge/NeoForge 安装器进程用，`launchAPIInstaller` 不建 GL 上下文）构造对象用。
         * 用户侧的渲染器只有 [ID_MOBILEGLUES] / [ID_MOBILEGL] / [ID_NGGL4ES] 三个。
         */
        const val ID_GL4ES = "f7e985d8-6d4c-f63c-d9f1-06074dab823a"

        /** Krypton Wrapper（libng_gl4es.so），1.17.1 及更早的兜底渲染器 */
        const val ID_NGGL4ES = "e7b90ed6-e518-4d4e-93dc-5c7133cd5b31"

        /** 内置 MobileGlues（libmobileglues.so），ID 一旦发布不可更改 */
        const val ID_MOBILEGLUES = "3c9b1d47-2a86-4e51-9f0c-6d1e8b7a4c25"

        /**
         * 内置 MobileGL（libMobileGL.so），26.3 起顶掉 MobileGlues。ID 一旦发布不可更改。
         *
         * ⚠️ **只编了 arm64-v8a**，32 位包里没有这个 .so —— 选中一个没有对应 .so 的
         * 渲染器会在启动时加载失败，所以判定要先问"这个包里到底有没有那个 .so"，
         * 见 [com.mio.manager.RendererManager.canUseMobileGL] 与
         * [com.mio.autofix.InstanceAutoFix.rendererFor]。
         */
        const val ID_MOBILEGL = "2e5a7c14-9d38-4b6f-a0e7-3c81f5d92b46"
    }

    fun getGLPath(): String {
        if (path.isEmpty()) return glName
        return "$path/$glName"
    }

    fun getEGLPath(): String {
        if (path.isEmpty()) return eglName
        return "$path/$eglName"
    }

    fun isEqual(id: String): Boolean {
        return this.id == id
    }

    override fun equals(other: Any?): Boolean {
        return if (other !is Renderer) false
        else id == other.id
    }

    override fun hashCode(): Int {
        return id.hashCode()
    }
}
