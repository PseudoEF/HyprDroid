# ADR 0004. Dotfiles: `hyprdroid.toml` v1

## Статус

Формат (TOML) и подход утверждены владельцем 2026-11-30. Схема v1 ниже — предложение исполнителя, открыта для правок до первого публичного релиза. Реализация идёт по шагам D-1…D-5.

## Контекст

Главный продуктовый цикл: увидеть rice → импортировать → получить тот же вид → изменить → экспортировать → поделиться. Сейчас настройки разнесены по трём DataStore (`shell`, `workspaces`, `workspace_engine`) и нескольким JSON-документам (`theme_configuration`, `panels_configuration`, `quick_settings_configuration`, `minimal_ui_configuration`). Они хранят и переносимые данные (тема, раскладка), и привязанные к устройству (SAF URI, `appWidgetId`, ID ярлыков, состояние тайлов).

## Решение

### Формат и библиотека

- Один человекочитаемый файл `hyprdroid.toml`, UTF-8, не больше 256 КиБ. Удобен для Git, ручной правки и будущей AI-генерации.
- Разбор и запись — [tomlj](https://github.com/tomlj/tomlj) 2.2.0 (Apache-2.0, TOML 1.0, встроенный ANTLR runtime BSD-3, без других зависимостей). Собственный парсер не пишем.
- Синтаксис Hyprland не копируем: секции названы по сущностям HyprDroid.

### Схема v1

```toml
schema = 1

[meta]
name = "Velvet Night"          # обязательное, до 80 символов
author = "someone"             # необязательные, до 80 / 400 символов
description = "Soft purple tiles"

[theme]                        # дизайн-токены ADR 0003; base — пресет, остальные поля его переопределяют
base = "velvet"
wallpaper_enabled = true       # процедурные обои темы вместо своих
[theme.colors]                 # background, surface, surface_alt, outline, text, text_muted,
accent = "#C7A4FF"             # accent, accent2, on_accent, success, warning, error
[theme.alpha]                  # surface, panel_outline, tile_outline, dock, tile (0.5..1 / 0..1)
[theme.borders]                # active_width, inactive_width, active_style = "solid"|"gradient", gradient_angle
[theme.shapes]                 # tile, panel, sheet, item, control, chip (dp)
[theme.gaps]                   # inner, outer, tile_padding (dp)
[theme.fonts]                  # ui, mono = "system-sans"|"system-mono"|"jetbrains-mono", scale, clock_weight
[theme.motion]                 # scale, workspace_transition
[theme.terminal]               # prompt, input, output, system, error, cursor, cursor_style
[theme.icons]                  # shape, style, tint
[theme.wallpaper]              # style = "rain"|"glow"|"grid"|"stars"|"solid"

[desktop]                      # mode, dock, drawer_topbar, drawer_dock, sidebar_button, wallpaper_scale, wallpaper_motion

[dock]
apps = ["org.mozilla.firefox/org.mozilla.fenix.HomeActivity"]

[[workspace]]                  # до 9 пространств в порядке файла (ADR 0005)
name = "term"                  # необязательное имя, до 24 символов
layout = "grid"                # grid | list
icon_size = 48
density = "compact"
spacing = 8
apps = ["com.termux/.app.TermuxActivity"]
[workspace.tiling]
open = true
[workspace.tiling.layout]      # дерево: split (direction, ratio, first, second) или window (module)
split = "vertical"
ratio = 0.45
first = { module = "hyprdroid.clock" }
second = { split = "horizontal", ratio = 0.5, first = { module = "hyprdroid.system" }, second = { module = "hyprdroid.command" } }

[panels.left]                  # scope, width, marker_width, touch_width, height, position, inset,
[panels.right]                 # marker, activation, swipe_threshold, modules (встроенные ID)

[quick_settings]
tiles = ["QS_WIFI", "QS_BLUETOOTH"]

[modules]
required = ["clock-tile"]      # пакеты .hyp, используемые тайлами; только сообщаются, не устанавливаются
```

### Что не экспортируется

SAF URI и файлы обоев, `appWidgetId` и привязки виджетов, ID Android-ярлыков, состояние тайлов и модулей, ключи, доверие и авторизации Developer Edition, разрешения overlay и Accessibility, история терминала. Виджеты и ярлыки при экспорте только перечисляются в отчёте. Включение overlay-панелей требует отдельного согласия Android и после импорта не включается само.

### Импорт

1. Размер больше 256 КиБ отклоняется до разбора.
2. Синтаксические ошибки показываются со строкой и столбцом.
3. `schema` больше поддерживаемой отклоняется. Отсутствующая `schema` считается ошибкой.
4. Значения проверяются существующей валидацией моделей (`validated()`, пределы токенов, `validComponent`). Неизвестные ключи и значения — предупреждения, не ошибки.
5. Приложения: точный компонент → любая launcher-Activity того же пакета → «нет на устройстве» (пропуск с отчётом).
6. Модули: встроенные ID; пакеты из `[modules]` — если установлены и допущены, иначе тайл получает нейтральный Module Picker и пакет попадает в отчёт с командой `hypr install`. Автоматической установки и исполнения нет.
7. Предпросмотр: тема и обои — живьём через черновик ADR 0003; остальное — сводка изменений по разделам.
8. Применение после явного подтверждения.

### Атомарность и откат

Три DataStore нельзя изменить одной транзакцией. Поэтому перед применением текущая конфигурация экспортируется во внутренний файл `files/dotfiles/backup-<время>.toml` (хранятся три последних). Затем хранилища обновляются по очереди, каждое — одной транзакцией. При ошибке выполняется компенсирующее применение снимка, а пользователь видит, что произошло. «Откатить последний импорт» применяет последний снимок тем же импортёром.

### Безопасность

Dotfile — только данные: нет команд, скриптов, Intent, путей к файлам, URL для скачивания и ключей. Строки ограничены по длине, массивы — по числу элементов, дерево тайлинга — по глубине (8) и числу окон (8). Импорт не меняет доверие, авторизации и разрешения.

## Шаги

| Шаг | Содержание |
| --- | --- |
| D-1 | Модель `Rice`, экспорт из текущих настроек, запись и чтение TOML, валидация с отчётом, unit-тесты |
| D-2 | Экран «Dotfiles»: экспорт в файл (SAF), открытие файла, отчёт и предпросмотр |
| D-3 | Применение со снимком и откатом, обработка отсутствующих приложений и модулей |
| D-4 | Три showcase-rice как файлы в репозитории (`rices/*.toml`) и инструментальный тест «экспорт → импорт → тот же вид» |
| D-5 | Документация `docs/user/DOTFILES.md` и схема `docs/dotfiles/SCHEMA.md` |

## Альтернативы

- JSON: проще технически, но без комментариев и хуже для ручной правки и diff.
- Собственный TOML-парсер: отклонено владельцем.
- Архив `.hyprrice` с изображениями: позже, после правил проверки ZIP и лицензий изображений; в v1 обои темы — процедурные.
