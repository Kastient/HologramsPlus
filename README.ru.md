# HologramsPlus

[English](README.md) · [Скачать плагин 1.0.0](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus-1.0.0.jar) · [Скачать ресурспак](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

Голограммы для Lumi и Nukkit-MOT. Закрепи надпись на стене или настрой её так, чтобы она поворачивалась к каждому игроку. В топе баланса каждый видит своё место и сумму на счёте.

![Слева таблица с полупрозрачными колонками, справа фиолетовый топ по балансу без фона](docs/images/holograms.png)

*Слева показан пример оформления таблицы убийств из тестовой версии. В 1.0.0 встроен только рейтинг по балансу EconomyAPI.*

## Установка

1. Используй Java 21. Положи `HologramsPlus-1.0.0.jar` в `plugins/`.
2. **Для полупрозрачного фона скачай [HologramsPlus.mcpack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack) отдельно** и положи в `resource_packs/`. Текст, HEX-цвета и градиенты работают и без пака.
3. Для топа баланса установи EconomyAPI. Перезапусти сервер и прими ресурспак при входе в игру.

## Первая голограмма

Зайди с правами OP, встань на место будущей надписи и введи `/holo create welcome`. Отойди на пару блоков. В файле `plugins/HologramsPlus/holograms/welcome.yml` замени раздел `lines`.

```yaml
lines:
  - '<gradient:#B183FF:#F1DDFF:#B183FF>Добро пожаловать</gradient>'
  - '&fТвой баланс  &#FFD572%player_balance_short%'
```

У каждой голограммы свой YAML. По умолчанию изменения видны после сохранения. Для ручной загрузки поставь `auto-reload: false` в `config.yml` и используй `/holo reload`.

## Поворот и размер

| Значение `rotation` | Как ведёт себя голограмма |
| --- | --- |
| `fixed` | Остаётся под заданным углом. Подходит для надписей на стене. |
| `horizontal` | Поворачивается за каждым игроком по горизонтали. Если взлететь, текст останется вертикальным. |
| `full` | Поворачивается и наклоняется к игроку с учётом высоты его глаз. |

В том же файле измени существующие параметры. Углы `yaw` и `pitch` действуют только в режиме `fixed`.

```yaml
rotation: fixed
yaw: 90            # Поворот в градусах
pitch: 0           # Наклон в градусах
scale: 1.0         # Масштаб текста
view-distance: 32  # Дальность показа в блоках
line-spacing: 1.35 # Расстояние между строками
shadow: true       # Тень текста
```

Для ровной стены выбери `yaw` 0°, 90°, 180° или 270°. Если текст смотрит в стену, прибавь 180°. Чтобы перенести надпись к себе, введи `/holo move welcome`. Точное положение центра задают `x`, `y` и `z`.

## Топ по балансу

Встань на место таблицы и введи `/holo move balance`. Открой `plugins/HologramsPlus/holograms/balance.yml` и поставь `enabled: true` в начале файла. По умолчанию [пример на 10 мест](src/main/resources/holograms/balance.yml) выключен.

В разделе `background` включи `enabled: true` и выбери `mode`. Значение `columns` даёт цельные колонки, `lines` разделяет строки, `full` создаёт общий фон. Для таблицы с колонками настрой непрозрачность в этом же файле.

| Параметр | По умолчанию | Что меняет |
| --- | --- | --- |
| `table.header-opacity` | 60% | Фон заголовков колонок |
| `table.body-opacity` | 35% | Фон мест с 1-го по 10-е и личной строки |
| `background.opacity` | 100% | Общая непрозрачность. Значение `50` уменьшает оба показателя вдвое. |

Чем ниже значение, тем лучше видна стена. Параметр `no-background: [1, 2]` убирает фон у первых двух строк. Чтобы убрать фон у одной ячейки, поставь `<no-bg>` перед её текстом.

[Все шесть плейсхолдеров](src/main/resources/placeholders.txt) берут данные из EconomyAPI. В `%bal_top_name_1%` и `%bal_top_short_1%` замени цифру на нужное место. Знак валюты уже входит в сумму.

## Команды для OP в игре

| Команда | Действие |
| --- | --- |
| `/holo create <id>` | Создать на уровне глаз |
| `/holo move <id>` | Перенести к себе |
| `/holo tp <id>` | Телепортироваться к голограмме |
| `/holo delete <id>` | Переместить файл в `archive/` |
| `/holo list` | Показать все ID |
| `/holo reload` | Перечитать YAML и символы из паков |

## Сборка и доработки

Запусти `./gradlew clean build` или `gradlew.bat clean build` на Windows. JAR появится в `build/libs/`, пак в `build/packs/`. Сборка проверяет конфиги и отрисовку. Для `PacketTest.run()` нужно запущенное ядро с зарегистрированным паком.

Проверено на Lumi 1.6.11, [Nukkit-MOT 3e0bb5e](https://github.com/MemoriesOfTime/Nukkit-MOT/commit/3e0bb5e8a656d2dbcea0ed7ed1d2abf74e4408dd) и EconomyAPI 2.0.7. Отображение на всех версиях клиента Bedrock не проверялось.

Хочешь добавить плейсхолдер? Внеси изменения в [PlaceholderEngine.java](src/main/java/io/github/kastient/hologramsplus/text/PlaceholderEngine.java), обнови справку, добавь тест и отправь pull request.

GNU Unifont 17.0.01 и его лицензия находятся в [unifont.zip](src/main/resources/unifont.zip).
