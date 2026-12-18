# HologramsPlus

[English](README.md) · [Скачать 1.0.0](https://github.com/Kastient/HologramsPlus/releases/tag/v1.0.0)

Настенные надписи, голограммы и топ по балансу для Lumi и Nukkit-MOT. У каждой голограммы свой YAML. В тексте работают цвета `&a`, `&#FFAA00` и градиенты.

## Установка

1. Нужна Java 21. Положи `HologramsPlus-1.0.0.jar` в `plugins/`.
2. Для полупрозрачного фона положи `HologramsPlus.mcpack` в `resource_packs/` и прими пак при входе в игру. Для баланса установи EconomyAPI.
3. Перезапусти сервер. Зайди с правами OP, встань на место будущей надписи и введи `/holo create welcome`. Отойди на пару блоков.
4. Открой `plugins/HologramsPlus/holograms/welcome.yml`. Изменения применяются при сохранении. Для ручной загрузки поставь `auto-reload: false` в `config.yml` и используй `/holo reload`.

Пример замены раздела `lines`

```yaml
lines:
  - '<gradient:#B183FF:#F1DDFF:#B183FF>Добро пожаловать</gradient>'
  - '&fТвой баланс  &#FFD572%player_balance_short%'
```

В режиме `rotation: fixed` задай `yaw` и `pitch` в градусах. Режим `horizontal` поворачивает текст к каждому игроку по горизонтали, а `full` учитывает и высоту.

## Топ по балансу

Введи `/holo move balance`, затем в [balance.yml](src/main/resources/holograms/balance.yml) поставь `enabled: true` в начале файла. По умолчанию пример выключен. В нижней строке каждый видит своё место и баланс. Непрозрачность шапки и строк задают `header-opacity` и `body-opacity`. Параметр `no-background: [1, 2]` убирает фон у заголовка и подзаголовка.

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
