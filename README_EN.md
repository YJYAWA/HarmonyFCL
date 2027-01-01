<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

An unofficial build of [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) for the Zhuoyitong container on HarmonyOS 5.0+ and Kirin chips.

</div>

[简体中文](./README.md) | English | [Русский язык](./README_RU.md)

Harmony FCL is based on [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) (a Minecraft: Java Edition launcher for Android, built on the core of [HMCL](https://github.com/HMCL-dev/HMCL) and the [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android) backend). The main changes are support for HarmonyOS's Zhuoyitong container and Kirin SoCs, built-in renderers, and removal of all Vulkan calls.

This project is not affiliated with the FoldCraftLauncher team or the MobileGlues team. It is distributed under GPL-3.0; see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md).

## Changes

- Works on HarmonyOS and Zhuoyitong: disables SVE on Kirin chips; fixes Forge, NeoForge and OptiFine installs and Forge modpack imports hanging on HarmonyOS 7; adds a "desktop keyboard and mouse compatibility (container)" option
- Bundles three renderers, MobileGlues, MobileGL and Krypton Wrapper, picked automatically by MC version: 1.17.1 and earlier use Krypton Wrapper, 1.18 to 26.2 use MobileGlues, 26.3 and later use MobileGL. No renderer plugin needed
- All Vulkan calls are removed; neither launching nor rendering goes through Vulkan
- The update check entry, the new version dialog and the changelog entry are removed
- Cancelling a modpack install stops writing right away, and a failed or cancelled install no longer leaves a version behind that cannot be deleted
- Package id `com.harmony.fcl`, app name Harmony FCL, can be installed alongside the official app
- Everything else from upstream is kept: all MC versions, mods, modpacks, resource packs, shaders, world management, multiple Java versions, control layout conversion, etc.

## Screenshots

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="Light theme">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="Dark theme">
  <img src="/.github/images/game.jpg" width="30%" alt="In game">
</div>

## Building

See [BUILD.md](BUILD.md) for build steps, signing keys and implementation details. The repository does not include a Microsoft login client id; when building yourself, set `oauth.api.key` in `local.properties`, otherwise Microsoft login will not work.

## License

GPL-3.0, see [LICENSE](LICENSE).

## Credits

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher): upstream project
- [HMCL](https://github.com/HMCL-dev/HMCL), [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android): core features and launch backend
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues), [MobileGL](https://github.com/MobileGL-Dev/MobileGL), [NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES): renderers

For the full dependency list and credits, see the upstream [README](https://github.com/FCL-Team/FoldCraftLauncher#readme).
