# HologramsPlus

[Русский](README.ru.md) · [Download plugin 1.0.0](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus-1.0.0.jar) · [Download resource pack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

Create floating signs and custom tables on Lumi and Nukkit-MOT. Set column widths, text alignment, background color and opacity for each table. Mount it on a wall or let it turn to face each player.

![A table with translucent columns on the left and a purple balance leaderboard without a background on the right](docs/images/holograms.png)

[Build the red table on the left](#red-table-from-the-screenshot) · [Get the YAML](https://raw.githubusercontent.com/Kastient/HologramsPlus/main/docs/examples/en/red-table.yml) · [Download the background resource pack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

## Install

1. Use Java 21. Put `HologramsPlus-1.0.0.jar` in `plugins/`.
2. **For translucent backgrounds, download [HologramsPlus.mcpack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack) separately** and put it in `resource_packs/`. Text, HEX colors and gradients work without the pack.
3. Install EconomyAPI for balance data. Restart the server and accept the resource pack when you join.

## Your first hologram

As an in-game operator, run `/holo create welcome` where you want the center of the sign. Step back a few blocks. In `plugins/HologramsPlus/holograms/welcome.yml`, replace the `lines` section.

```yaml
lines:
  - '<gradient:#B183FF:#F1DDFF:#B183FF>Welcome</gradient>'
  - '&fYour balance  &#FFD572%player_balance_short%'
```

Each hologram has its own YAML file. Saving updates the display automatically. To apply changes manually, set `auto-reload: false` in `config.yml` and use `/holo reload`.

## Rotation and size

| `rotation` | How the sign moves |
| --- | --- |
| `fixed` | Keeps the angles you set. Use this for wall signs. |
| `horizontal` | Turns toward each viewer and stays upright even when they fly above it. |
| `full` | Turns and tilts toward each viewer at eye level. |

Edit the existing settings in the same file. Only `fixed` uses `yaw` and `pitch`.

```yaml
rotation: fixed
yaw: 90            # Turn in degrees
pitch: 0           # Tilt in degrees
scale: 1.0         # Text size multiplier
view-distance: 32  # Visible range in blocks
line-spacing: 1.35 # Space between lines
shadow: true       # Text shadow
```

For a straight wall, try 0°, 90°, 180° or 270° for `yaw`. If the sign faces the wall, add 180°. Run `/holo move welcome` to bring the sign to you. Adjust `x`, `y` and `z` to position its center precisely.

## Red table from the screenshot

**Translucent columns require [HologramsPlus.mcpack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack).** Download it separately, put it in the server’s `resource_packs/` folder, restart the server and accept the pack when you join.

Choose one of these ready-to-use files.

| File | What players see |
| --- | --- |
| [red-table.yml](docs/examples/en/red-table.yml) | The layout on the left with English headings. Names, scores and the footer are static. Version 1.0.0 does not track kills. [Use the original Russian labels](docs/examples/ru/red-table.yml) to match the screenshot exactly. |
| [red-balance.yml](docs/examples/en/red-balance.yml) | The same red table with live EconomyAPI data. Each viewer sees their own rank and balance in the footer. |

1. Create `plugins/HologramsPlus/holograms/red-table.yml` and paste the complete example below. For live balances, download `red-balance.yml` from the table above into the same folder instead. Run `/holo reload`. The file already defines the hologram ID, so skip `/holo create`.
2. Stand where you want the center of the table. Run `/holo move red-table` or `/holo move red-balance` to match the file you chose.
3. Change the first `enabled: false` to `enabled: true`. The move command sets the angle, so set `yaw: 90` and `pitch: 0` after moving to match the screenshot’s orientation. Adjust `yaw` for your wall and save. Run `/holo reload` again if automatic reload is disabled.

### Complete red-table.yml

```yaml
# Static sample from the screenshot. This table does not track kills.
# Translucent backgrounds require HologramsPlus.mcpack.
# Run /holo move red-table, then set the first enabled below to true.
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
  - '&#EA353BTop Kills'
  - '&#A8A4A4All time'
  - '&#F4F4F4# | &#F4F4F4Player | &#F4F4F4Kills'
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

### How the layout works

`columns: [24, 102, 122]` sets the minimum column widths in pixels. The rank and name are centered, and the score is left-aligned. Set `gap: 2` for a two-pixel gap and `title-scale: 2` to double the title size. Use `no-background: [1, 2]` to leave the first two lines clear.

For the look in the screenshot, use `mode: columns`, `color: '#000000'`, `opacity: 100` and `corners: square` under `background`. Under `table`, set `header-opacity: 60` and `body-opacity: 35` for a darker header and lighter rows. The wood behind the text is an in-game wall.

Each item under `lines` is one row. Two `|` separators split a row into rank, name and score. The first row with separators becomes the header. The blank line `- ''` leaves a gap before the footer.

### Hide backgrounds while keeping the text

**An entire row.** Count items under `lines` from 1, including blank rows. The title and subtitle are 1 and 2, the header is 3, first place is 4, the blank row is 14 and the footer is 15. To clear the first-place row as well, replace the existing `no-background` setting.

```yaml
no-background: [1, 2, 4]
```

To clear the title, subtitle and footer instead, use `no-background: [1, 2, 15]`.

**Just one name.** Restore `no-background: [1, 2]` and replace the first-place row. Put `<no-bg>` at the start of the cell before the color code. The rank and score keep their backgrounds.

```yaml
  - '&#E33A41#1 | <no-bg>&#DE343ASnowDrift | &#FF747B☠ 65'
```

**The whole table.** Set `enabled: false` under `background`. Keep the top-level `enabled: true` so the hologram stays visible.

## Balance leaderboard

Stand where you want the table and run `/holo move balance`. Open `plugins/HologramsPlus/holograms/balance.yml` and set the top-level `enabled: true`. The [top 10 example](src/main/resources/holograms/balance.yml) starts disabled.

Under `background`, set `enabled: true` and choose a `mode`. Use `columns` for continuous columns, `lines` for separate rows or `full` for one panel. For the column layout, adjust opacity in the same file.

| Setting | Default | Controls |
| --- | --- | --- |
| `table.header-opacity` | 60% | Column headings |
| `table.body-opacity` | 35% | Top 10 rows and the viewer’s own row |
| `background.opacity` | 100% | Overall opacity. Set it to `50` to halve both values. |

Lower values let more of the wall show through.

[All six placeholders](src/main/resources/placeholders.txt) use EconomyAPI. Replace the final number in `%bal_top_name_1%` and `%bal_top_short_1%` with the rank you want. Amounts already include the currency symbol.

## Operator commands

| Command | Action |
| --- | --- |
| `/holo create <id>` | Create a sign at eye level |
| `/holo move <id>` | Bring a sign to you |
| `/holo tp <id>` | Teleport near a sign |
| `/holo delete <id>` | Move its file to `archive/` |
| `/holo list` | Show all IDs |
| `/holo reload` | Reload YAML and font glyphs |

## Build and contribute

Run `./gradlew clean build` or `gradlew.bat clean build` on Windows. The JAR goes to `build/libs/` and the pack to `build/packs/`. The build runs configuration and rendering tests. `PacketTest.run()` needs a running server with the pack registered.

Server tests used Lumi 1.6.11, [Nukkit-MOT 3e0bb5e](https://github.com/MemoriesOfTime/Nukkit-MOT/commit/3e0bb5e8a656d2dbcea0ed7ed1d2abf74e4408dd) and EconomyAPI 2.0.7. Packet tests do not verify graphics on every Bedrock client.

For new placeholders, edit [PlaceholderEngine.java](src/main/java/io/github/kastient/hologramsplus/text/PlaceholderEngine.java), update the placeholder list and add a test. Pull requests are welcome.

GNU Unifont 17.0.01 and its license are bundled in [unifont.zip](src/main/resources/unifont.zip).
