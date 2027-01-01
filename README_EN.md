<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

An **unofficial fork** of [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher), tailored for **HarmonyOS 5.0+ (Zhuoyitong container) and Kirin SoCs**.

</div>

🌍 **Language**  
[简体中文](./README.md) | English | [Русский язык](./README_RU.md)

> ✨ **About**  
> Harmony FCL is based on [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) (a Minecraft: Java Edition launcher for Android, powered by the core of [HMCL](https://github.com/HMCL-dev/HMCL) and the [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android) backend). It adds dedicated support for HarmonyOS's Zhuoyitong container and Kirin SoCs, embeds the renderers, and removes every Vulkan call path.

> **Unofficial build**: not affiliated with the FoldCraftLauncher team or the MobileGlues team. This project is a GPL-3.0 derivative; see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md).

---

## 🚀 Features

- **HarmonyOS / Zhuoyitong support**: disables SVE vectorization on Kirin SoCs; fixes Forge / NeoForge / OptiFine installation and Forge-based modpack import hanging on HarmonyOS 7; adds a "Desktop keyboard & mouse compatibility (container)" toggle
- **Three built-in renderers**: MobileGlues, MobileGL and Krypton Wrapper, selected automatically by MC version (≤ 1.17.1 → Krypton Wrapper; 1.18 – 26.2 → MobileGlues; 26.3+ → MobileGL). No renderer plugins required
- **No Vulkan**: all Vulkan call paths are removed at source level, both at launch and in rendering
- **No update prompts**: update check entry, new-version dialog and changelog entry are removed at source level
- **More reliable installs**: cancelling an install/import stops writes immediately; failed or cancelled installs are cleaned up automatically and can be deleted manually
- **Coexists with official FCL**: package id `com.harmony.fcl`, app name Harmony FCL, separate data directory
- **Full upstream feature set**: all MC versions, mods/modpacks/resource packs/shaders/worlds, multi-version Java (8/17/21/25), control layout import/export and more

---

## 🎮 Screenshots

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="Light theme">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="Dark theme">
  <img src="/.github/images/game.jpg" width="30%" alt="In game">
</div>

---

## 🔨 Building

See [BUILD.md](BUILD.md) for build instructions, signing key notes and implementation details.

*Note: this fork ships without a Microsoft OAuth client id. Set `oauth.api.key` in `local.properties` before building, otherwise Microsoft login will not work.*

---

## 📜 License

Licensed under the **[GPL-3.0 License](https://www.gnu.org/licenses/gpl-3.0.html)**.

---

## 🤝 Credits

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher): upstream project
- [HMCL](https://github.com/HMCL-dev/HMCL), [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android): core features and launch backend
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues), [MobileGL](https://github.com/MobileGL-Dev/MobileGL), [NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES): renderers
- For the full dependency and thanks list, see the upstream [README](https://github.com/FCL-Team/FoldCraftLauncher#readme)
