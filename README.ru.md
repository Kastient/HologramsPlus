# HologramsPlus

[English](README.md) · [Скачать плагин 1.0.0](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus-1.0.0.jar) · [Скачать ресурспак](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

Создавай надписи и таблицы для Lumi и Nukkit-MOT. В каждой таблице можно задать ширину колонок, выравнивание текста, цвет и прозрачность фона. Закрепи её на стене или настрой поворот к каждому игроку.

![Слева таблица с полупрозрачными колонками, справа фиолетовый топ по балансу без фона](docs/images/holograms.png)

[Повторить красную таблицу слева](#красная-таблица-как-на-скриншоте) · [Скачать YAML](https://raw.githubusercontent.com/Kastient/HologramsPlus/main/docs/examples/ru/red-table.yml) · [Скачать ресурспак для фона](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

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

## Красная таблица как на скриншоте

**Для полупрозрачных колонок нужен [HologramsPlus.mcpack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack).** Скачай его отдельно, положи в `resource_packs/` на сервере, перезапусти сервер и прими пак при входе.

Выбери один из двух готовых файлов.

| Файл | Что увидят игроки |
| --- | --- |
| [red-table.yml](docs/examples/ru/red-table.yml) | Красную таблицу, как слева на скриншоте. Ники, результаты и нижняя строка заданы вручную. Версия 1.0.0 не считает убийства. |
| [red-balance.yml](docs/examples/ru/red-balance.yml) | Такое же оформление с данными EconomyAPI. Внизу каждый видит своё место и баланс. |

1. Создай файл `plugins/HologramsPlus/holograms/red-table.yml` и скопируй в него весь пример ниже. Для живого топа вместо этого скачай `red-balance.yml` из таблицы выше в ту же папку. Выполни `/holo reload`. Файл уже содержит ID, поэтому создавать голограмму командой не нужно.
2. Встань там, где должен быть центр таблицы. Введи `/holo move red-table` или `/holo move red-balance` в зависимости от файла.
3. В начале файла замени `enabled: false` на `enabled: true`. Команда `move` меняет угол, поэтому для ориентации со скрина после переноса поставь `yaw: 90` и `pitch: 0`. Для другой стены подбери свой `yaw`. Сохрани файл. Если автозагрузка выключена, повтори `/holo reload`.

### Полный файл red-table.yml

```yaml
# Данные со скриншота заданы вручную. Убийства не подсчитываются.
# Для полупрозрачного фона нужен HologramsPlus.mcpack.
# Выполни /holo move red-table, затем поставь enabled: true в начале файла.
id: 'red-table'
enabled: false
world: 'world'
x: 0
y: 80
z: 0
rotation: fixed
yaw: 90.0
pitch: 0.0
scale: 0.75
view-distance: 32
line-spacing: 1.35
shadow: true

background:
  enabled: true
  mode: columns
  color: '#000000'
  opacity: 100
  corners: square

no-background: [1, 2]
columns: [24, 102, 122]
table:
  align: [center, center, left]
  gap: 2
  title-scale: 2
  header: true
  header-opacity: 60
  body-opacity: 35
  padding: 0

lines:
  - '&#EA353BТоп по убийствам'
  - '&#A8A4A4За всё время'
  - '&#F4F4F4№ | &#F4F4F4Ник | &#F4F4F4Убийство'
  - '&#E33A41#1 | &#DE343ASnowDrift | &#FF747B☠ 65'
  - '&#E33A41#2 | &#DE343AJunoLite | &#FF747B☠ 62'
  - '&#E33A41#3 | &#DE343AWindrush | &#FF747B☠ 58'
  - '&#E33A41#4 | &#DE343AKirimo | &#FF747B☠ 41'
  - '&#E33A41#5 | &#DE343AFrostVale | &#FF747B☠ 21'
  - '&#E33A41#6 | &#DE343AMistByte | &#FF747B☠ 18'
  - '&#E33A41#7 | &#DE343ALunarTide | &#FF747B☠ 14'
  - '&#E33A41#8 | &#DE343ALumaSky | &#FF747B☠ 4'
  - '&#E33A41#9 | &#DE343AKAST1ENT | &#FF747B☠ 2'
  - '&#E33A41#10 | &#DE343AMiraSolo | &#FF747B☠ 1'
  - ''
  - '&#E33A41#9 | &#FAFAFAKAST1ENT | &#FF747B☠ 2'
```

### Как устроена таблица

`columns: [24, 102, 122]` задаёт минимальную ширину колонок в пикселях. Место и ник стоят по центру, результат прижат к левому краю. За расстояние между колонками отвечает `gap: 2`, за двойной размер заголовка — `title-scale: 2`. Параметр `no-background: [1, 2]` убирает фон у двух верхних строк.

Для эффекта со скриншота в разделе `background` оставь `mode: columns`, `color: '#000000'`, `opacity: 100` и `corners: square`. В разделе `table` задай `header-opacity: 60` и `body-opacity: 35`. Фон шапки будет темнее фона строк. Дерево за текстом — стена в игре.

Каждая запись под `lines` — одна строка. Два разделителя `|` делят её на место, ник и результат. Первая строка с разделителями становится шапкой. Пустая строка `- ''` отделяет нижнюю строку от топа.

### Как убрать фон и оставить текст

**У целой строки.** Считай записи в `lines` с единицы, включая пустые. В примере заголовок и подзаголовок занимают строки 1 и 2, шапка — 3, первое место — 4, пустая строка — 14, нижняя — 15. Чтобы убрать фон и у первого места, замени существующий параметр `no-background`.

```yaml
no-background: [1, 2, 4]
```

Для заголовка, подзаголовка и нижней строки используй `no-background: [1, 2, 15]`.

**Только у ника.** Верни `no-background: [1, 2]` и замени строку первого места. Метка `<no-bg>` ставится в начале ячейки перед кодом цвета. У номера и результата фон останется.

```yaml
  - '&#E33A41#1 | <no-bg>&#DE343ASnowDrift | &#FF747B☠ 65'
```

**У всей таблицы.** Внутри `background` поставь `enabled: false`. В самом начале файла оставь `enabled: true`, иначе отключится вся голограмма.

## Топ по балансу

Встань на место таблицы и введи `/holo move balance`. Открой `plugins/HologramsPlus/holograms/balance.yml` и поставь `enabled: true` в начале файла. По умолчанию [пример на 10 мест](src/main/resources/holograms/balance.yml) выключен.

В разделе `background` включи `enabled: true` и выбери `mode`. Значение `columns` даёт цельные колонки, `lines` разделяет строки, `full` создаёт общий фон. Для таблицы с колонками настрой непрозрачность в этом же файле.

| Параметр | По умолчанию | Что меняет |
| --- | --- | --- |
| `table.header-opacity` | 60% | Фон заголовков колонок |
| `table.body-opacity` | 35% | Фон мест с 1-го по 10-е и личной строки |
| `background.opacity` | 100% | Общая непрозрачность. Значение `50` уменьшает оба показателя вдвое. |

Чем ниже значение, тем лучше видна стена.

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
