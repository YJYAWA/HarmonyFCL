<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

Неофициальная сборка [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) для контейнера Zhuoyitong в HarmonyOS 5.0+ и процессоров Kirin.

</div>

[简体中文](./README.md) | [English](./README_EN.md) | Русский язык

Harmony FCL основан на [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) (лаунчер Minecraft: Java Edition для Android на базе ядра [HMCL](https://github.com/HMCL-dev/HMCL) и бэкенда [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)). Основные изменения: поддержка контейнера Zhuoyitong в HarmonyOS и процессоров Kirin, встроенные рендереры и полное удаление вызовов Vulkan.

Проект не связан с командами FoldCraftLauncher и MobileGlues. Распространяется под GPL-3.0, лицензии см. в [LICENSE](LICENSE) и [NOTICE.md](NOTICE.md).

## Изменения

- Работа в HarmonyOS и Zhuoyitong: SVE отключается на процессорах Kirin; исправлено зависание установки Forge, NeoForge и OptiFine и импорта сборок с Forge в HarmonyOS 7; добавлен параметр «совместимость клавиатуры и мыши (контейнер)»
- Встроены три рендерера: MobileGlues, MobileGL и Krypton Wrapper. Они выбираются автоматически по версии MC: 1.17.1 и раньше — Krypton Wrapper, 1.18–26.2 — MobileGlues, 26.3 и новее — MobileGL. Плагин рендерера не нужен
- Все вызовы Vulkan удалены: ни запуск, ни рендеринг не используют Vulkan
- Удалены пункт проверки обновлений, окно новой версии и список изменений
- Отмена установки сборки сразу прекращает запись; после ошибки или отмены не остаётся версии, которую нельзя удалить
- Имя пакета `com.harmony.fcl`, название Harmony FCL — можно ставить рядом с официальной версией
- Всё остальное из оригинала сохранено: любые версии MC, моды, сборки, ресурспаки, шейдеры, миры, несколько версий Java, конвертация раскладок управления и т. д.

## Скриншоты

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="Светлая тема">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="Тёмная тема">
  <img src="/.github/images/game.jpg" width="30%" alt="В игре">
</div>

## Сборка

Инструкция по сборке, ключи подписи и подробности — в [BUILD.md](BUILD.md). В репозитории нет client id для входа через Microsoft; при самостоятельной сборке укажите `oauth.api.key` в `local.properties`, иначе вход через Microsoft работать не будет.

## Лицензия

GPL-3.0, см. [LICENSE](LICENSE).

## Благодарности

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher): оригинальный проект
- [HMCL](https://github.com/HMCL-dev/HMCL), [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android): ядро и бэкенд запуска
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues), [MobileGL](https://github.com/MobileGL-Dev/MobileGL), [NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES): рендереры

Полный список зависимостей и благодарностей — в [README](https://github.com/FCL-Team/FoldCraftLauncher#readme) оригинала.
