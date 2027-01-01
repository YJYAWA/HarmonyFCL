<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

[FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) 的**非官方适配分支**，面向**鸿蒙 5.0+（卓易通容器）与麒麟 SoC**。

</div>

🌍 **语言**  
简体中文 | [English](./README_EN.md) | [Русский язык](./README_RU.md)

> ✨ **项目简介**  
> Harmony FCL 基于 [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher)（Android 平台 Minecraft: Java Edition 启动器，核心来自 [HMCL](https://github.com/HMCL-dev/HMCL)，启动后端来自 [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)），针对纯血鸿蒙的卓易通容器与麒麟 SoC 做了专门适配，并内嵌渲染器、移除全部 Vulkan 调用路径。

> **非官方修改版**：与 FoldCraftLauncher 官方团队、MobileGlues 官方团队均无关系。本项目是 GPL-3.0 衍生作品，许可证见 [LICENSE](LICENSE) 与 [NOTICE.md](NOTICE.md)。

---

## 🚀 主要特性

- **鸿蒙 / 卓易通适配**：麒麟 SoC 禁用 SVE 向量化；修复鸿蒙 7 下 Forge / NeoForge / OptiFine 安装与带 Forge 的整合包导入卡死；新增「桌面键鼠兼容（容器）」开关
- **渲染器内置且收窄到三个**：MobileGlues、MobileGL、Krypton Wrapper，按 MC 版本自动选择（1.17.1 及更早 → Krypton Wrapper；1.18 ~ 26.2 → MobileGlues；26.3+ → MobileGL），无需安装渲染器插件
- **源码级移除 Vulkan**：启动路径与游戏渲染均不调用 Vulkan
- **源码级移除更新提示**：没有检查更新入口、新版本弹窗与更新日志入口
- **安装更稳**：取消安装/导入立即停止写入，失败或取消后自动清理残留版本并可手动删除
- **与官方版共存**：包名 `com.harmony.fcl`，应用名 Harmony FCL，数据目录独立
- **保留上游全部功能**：全版本 MC、模组/整合包/资源包/光影/世界管理、多版本 Java（8/17/21/25）、控制布局导入/导出（含 FCL / ZL2 布局互转）等

---

## 🎮 使用截图

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="浅色界面">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="深色界面">
  <img src="/.github/images/game.jpg" width="30%" alt="游戏画面">
</div>

---

## 🔨 构建

构建方法、签名密钥说明与改动细节见 [BUILD.md](BUILD.md)。

*注：本分支不包含 Microsoft OAuth client id，自行构建前请在 `local.properties` 配置 `oauth.api.key`，否则微软登录不可用。*

---

## 📜 开源协议

本项目采用 **[GPL-3.0 License](https://www.gnu.org/licenses/gpl-3.0.html)** 授权。

---

## 🤝 致谢

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher)：上游项目
- [HMCL](https://github.com/HMCL-dev/HMCL)、[Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)：核心功能与启动后端
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues)、[MobileGL](https://github.com/MobileGL-Dev/MobileGL)、[NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES)：渲染器
- 其余依赖与致谢列表见上游 [README](https://github.com/FCL-Team/FoldCraftLauncher#readme)
