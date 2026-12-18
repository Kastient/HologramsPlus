# HologramsPlus

[Русский](README.ru.md) · [Download 1.0.0](https://github.com/Kastient/HologramsPlus/releases/tag/v1.0.0)

Create wall signs, floating text and a balance leaderboard on Lumi or Nukkit-MOT. Each hologram has its own YAML file. Text supports `&a` colors, `&#FFAA00` and gradients.

## Install

1. Use Java 21. Put `HologramsPlus-1.0.0.jar` in `plugins/`.
2. For translucent backgrounds, put `HologramsPlus.mcpack` in `resource_packs/` and accept the pack in Bedrock. Install EconomyAPI for balance data.
3. Restart the server. As an in-game operator, run `/holo create welcome` where you want the center of the sign. Step back to see it.
4. Edit `plugins/HologramsPlus/holograms/welcome.yml`. Saving updates the display automatically. To apply changes manually, set `auto-reload: false` in `config.yml` and use `/holo reload`.

Replace the `lines` section, for example

```yaml
lines:
  - '<gradient:#B183FF:#F1DDFF:#B183FF>Welcome</gradient>'
  - '&fYour balance  &#FFD572%player_balance_short%'
```

Use `rotation: fixed` with `yaw` and `pitch` in degrees, `horizontal` to turn towards each viewer, or `full` to follow their height too.

## Balance leaderboard

Run `/holo move balance`, then set the top-level `enabled: true` in [balance.yml](src/main/resources/holograms/balance.yml). It starts disabled. The last row shows each viewer their rank and balance. Change `header-opacity` and `body-opacity` to adjust the panels. `no-background: [1, 2]` leaves the title and subtitle clear.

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
