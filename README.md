# HologramsPlus

[Русский](README.ru.md) · [Download plugin 1.0.0](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus-1.0.0.jar) · [Download resource pack](https://github.com/Kastient/HologramsPlus/releases/download/v1.0.0/HologramsPlus.mcpack)

Create wall signs and floating text on Lumi and Nukkit-MOT. Keep a sign fixed or have it turn to face each player. The balance leaderboard shows each viewer their own rank and balance.

![A table with translucent columns on the left and a purple balance leaderboard without a background on the right](docs/images/holograms.png)

*The kills table on the left illustrates a layout from a test build. Version 1.0.0 includes only the EconomyAPI balance leaderboard.*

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

## Balance leaderboard

Stand where you want the table and run `/holo move balance`. Open `plugins/HologramsPlus/holograms/balance.yml` and set the top-level `enabled: true`. The [top 10 example](src/main/resources/holograms/balance.yml) starts disabled.

Under `background`, set `enabled: true` and choose a `mode`. Use `columns` for continuous columns, `lines` for separate rows or `full` for one panel. For the column layout, adjust opacity in the same file.

| Setting | Default | Controls |
| --- | --- | --- |
| `table.header-opacity` | 60% | Column headings |
| `table.body-opacity` | 35% | Top 10 rows and the viewer’s own row |
| `background.opacity` | 100% | Overall opacity. Set it to `50` to halve both values. |

Lower values let more of the wall show through. Use `no-background: [1, 2]` to leave the first two lines clear. To skip a single cell, put `<no-bg>` before its text.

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
