<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

[FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) 的非官方修改版，面向鸿蒙 5.0+ 的卓易通容器和麒麟芯片。

</div>

简体中文 | [English](./README_EN.md) | [Русский язык](./README_RU.md)

Harmony FCL 基于 [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher)（Android 上的 Minecraft Java 版启动器，核心来自 [HMCL](https://github.com/HMCL-dev/HMCL)，启动后端来自 [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)）。主要改动是针对鸿蒙卓易通和麒麟做了适配，内置了渲染器，并移除了所有 Vulkan 调用。

本项目与 FoldCraftLauncher 官方团队、MobileGlues 官方团队无关，按 GPL-3.0 分发，许可证见 [LICENSE](LICENSE) 和 [NOTICE.md](NOTICE.md)。

## 改动内容

- 适配鸿蒙和卓易通：麒麟芯片上关闭 SVE；修复鸿蒙 7 下安装 Forge、NeoForge、OptiFine 以及导入带 Forge 的整合包卡住的问题；新增「桌面键鼠兼容（容器）」选项
- 内置 MobileGlues、MobileGL、Krypton Wrapper 三个渲染器，按 MC 版本自动选择：1.17.1 及更早用 Krypton Wrapper，1.18 到 26.2 用 MobileGlues，26.3 及以后用 MobileGL。不需要另外装渲染器插件
- 去掉了所有 Vulkan 调用，启动和游戏渲染都不走 Vulkan
- 去掉了更新检查入口、新版本弹窗和更新日志入口
- 取消整合包安装会立刻停止写入，失败或取消后不会留下删不掉的版本
- 包名 `com.harmony.fcl`，应用名 Harmony FCL，可以和官方版同时安装
- 上游的其他功能都保留：全版本 MC、模组、整合包、资源包、光影、世界管理、多版本 Java、控制布局转换等

## 截图

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="浅色界面">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="深色界面">
  <img src="/.github/images/game.jpg" width="30%" alt="游戏画面">
</div>

## 构建

构建方法、签名密钥和改动细节见 [BUILD.md](BUILD.md)。仓库里没有放微软登录的 client id，自己编译时需要在 `local.properties` 里填 `oauth.api.key`，否则微软登录用不了。

## 许可证

GPL-3.0，见 [LICENSE](LICENSE)。

## 致谢

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher)：上游项目
- [HMCL](https://github.com/HMCL-dev/HMCL)、[Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)：核心功能和启动后端
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues)、[MobileGL](https://github.com/MobileGL-Dev/MobileGL)、[NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES)：渲染器

其余依赖和致谢见上游 [README](https://github.com/FCL-Team/FoldCraftLauncher#readme)。
