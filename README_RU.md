<div align="center">
    <img width="75" src="/FCL/src/main/res/drawable/img_app.png"></img>
</div>

<h1 align="center">Harmony FCL</h1>

<div align="center">

**Неофициальный форк** [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher), адаптированный под **HarmonyOS 5.0+ (контейнер Zhuoyitong) и процессоры Kirin**.

</div>

🌍 **Язык**  
[简体中文](./README.md) | [English](./README_EN.md) | Русский язык

> ✨ **О проекте**  
> Harmony FCL основан на [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher) (лаунчер Minecraft: Java Edition для Android на базе ядра [HMCL](https://github.com/HMCL-dev/HMCL) и бэкенда [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android)). Добавлена поддержка контейнера Zhuoyitong и процессоров Kirin, встроены рендереры и полностью удалены все вызовы Vulkan.

> **Неофициальная сборка**: не связана с командами FoldCraftLauncher и MobileGlues. Проект является производной работой под GPL-3.0; лицензии см. в [LICENSE](LICENSE) и [NOTICE.md](NOTICE.md).

---

## 🚀 Возможности

- **Поддержка HarmonyOS / Zhuoyitong**: отключение SVE-векторизации на Kirin; исправлено зависание установки Forge / NeoForge / OptiFine и импорта сборок с Forge в HarmonyOS 7; добавлен переключатель «совместимость клавиатуры и мыши (контейнер)»
- **Три встроенных рендерера**: MobileGlues, MobileGL и Krypton Wrapper, выбираются автоматически по версии MC (≤ 1.17.1 → Krypton Wrapper; 1.18–26.2 → MobileGlues; 26.3+ → MobileGL). Плагины рендереров не требуются
- **Без Vulkan**: все вызовы Vulkan удалены на уровне исходного кода — и при запуске, и при рендеринге
- **Без уведомлений об обновлениях**: пункт проверки обновлений, окно новой версии и список изменений удалены на уровне исходного кода
- **Надёжная установка**: отмена установки/импорта сразу прекращает запись; после ошибки или отмены остатки автоматически очищаются и удаляются вручную
- **Сосуществует с официальным FCL**: имя пакета `com.harmony.fcl`, название Harmony FCL, отдельный каталог данных
- **Все функции оригинала**: любые версии MC, моды/сборки/ресурспаки/шейдеры/миры, несколько версий Java (8/17/21/25), импорт/экспорт раскладок управления и другое

---

## 🎮 Скриншоты

<div align="center">
  <img src="/.github/images/ui_main_light.jpg" width="30%" alt="Светлая тема">
  <img src="/.github/images/ui_main_dark.jpg" width="30%" alt="Тёмная тема">
  <img src="/.github/images/game.jpg" width="30%" alt="В игре">
</div>

---

## 🔨 Сборка

Инструкция по сборке, подпись и подробности изменений — в [BUILD.md](BUILD.md).

*Примечание: в форке нет Microsoft OAuth client id. Перед сборкой укажите `oauth.api.key` в `local.properties`, иначе вход через Microsoft работать не будет.*

---

## 📜 Лицензия

Проект распространяется по лицензии **[GPL-3.0](https://www.gnu.org/licenses/gpl-3.0.html)**.

---

## 🤝 Благодарности

- [FoldCraftLauncher](https://github.com/FCL-Team/FoldCraftLauncher): оригинальный проект
- [HMCL](https://github.com/HMCL-dev/HMCL), [Amethyst-Android](https://github.com/AngelAuraMC/Amethyst-Android): ядро и бэкенд запуска
- [MobileGlues](https://github.com/MobileGL-Dev/MobileGlues), [MobileGL](https://github.com/MobileGL-Dev/MobileGL), [NG-GL4ES](https://github.com/ShirosakiMio/NG-GL4ES): рендереры
- Полный список зависимостей и благодарностей — в [README](https://github.com/FCL-Team/FoldCraftLauncher#readme) оригинала
