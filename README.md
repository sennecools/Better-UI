# Better-UI

[![Release](https://img.shields.io/github/v/release/sennecools/Better-UI?label=version&color=blue)](https://github.com/sennecools/Better-UI/releases/latest)
![Minecraft 1.21.1](https://img.shields.io/badge/minecraft-1.21.1-62B47A)
![Loader: NeoForge](https://img.shields.io/badge/loader-NeoForge-F16436)
[![CI](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml/badge.svg)](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

Better-UI is a NeoForge mod that adds a player menu and a better chat to Minecraft. Press **U** to open the menu.

**[Download the latest version](https://github.com/sennecools/Better-UI/releases/latest)**

![The Home screen with your character, level and the current event](docs/screenshots/home.png)

## Install

Better-UI works with NeoForge modpacks for Minecraft 1.21.1, such as All the Mods 10. It does not need other mods.

1. Open the [latest release](https://github.com/sennecools/Better-UI/releases/latest) and download the file that starts
   with `betterui-neoforge-1.21.1` and ends in `.jar`.
2. Open the folder of your modpack:
   - **CurseForge:** open the modpack, click the three dots and choose **Open Folder**.
   - **Prism Launcher:** select the modpack and click **Folder**.
   - **Modrinth App:** open the modpack, click the three dots and choose **Open folder**.
3. Put the file in the `mods` folder. In Prism Launcher, that folder is inside `minecraft` or `.minecraft`. Do not unzip
   the file.
4. Start the game, join your server and press **U**.

To remove the mod, delete the file.

### Update

From version 3.3.0, the game tells you when a new version is out, on the title screen and in chat. Click **Update**, wait
a moment and restart the game. The new version removes the old file the next time you start.

Do you have an older version, or do you see **Download** instead of **Update**? Then update by hand: close the game,
delete the old Better-UI file from the `mods` folder and put the new one there.

## Features

### Player menu

These screens work on servers that also use Better-UI. A server chooses which parts it offers, so some screens can be
unavailable.

| Today: daily challenges and login streak | Wardrobe: titles, badges, name colors and trails |
|---|---|
| ![The Today screen with four challenges](docs/screenshots/today.png) | ![The Wardrobe screen with a flame trail on the character](docs/screenshots/wardrobe.png) |
| **Shop: browse, search and buy** | **Events: time left, scores and rewards** |
| ![The Shop screen with items and prices](docs/screenshots/shop.png) | ![The Events screen with a running scavenger hunt](docs/screenshots/events.png) |

The menu also has a random teleport, your block limits, and the speed of the server and your base. Menus that a server
opens with commands, such as `/today` and `/dailies`, get the same look.

### Chat and player list

- Player faces next to messages
- Rank badges in chat, in the player list and above players
- GIFs and images in the chat itself, and a still picture for many Discord videos
- A picker for GIFs, stickers and emotes, with GIF search and trending GIFs, on servers that offer it
- Discord messages with emotes, replies and reactions

![Chat with player faces, rank badges, emotes and a GIF, next to the GIF picker](docs/screenshots/chat.png)

![Player list with rank badges and playtime](docs/screenshots/tablist.png)

## Settings

Click the gear in the menu to change the look or turn features off. You can choose between three styles:

| Style | Look |
|---|---|
| **Minecraft+** | Minecraft font, with all chat features. This is the default. |
| **Modern** | Smooth font, with all chat features |
| **Vanilla** | The normal Minecraft chat and player list. The new menus stay on. |

To use another key than **U**, go to **Options > Controls > Key Binds** and look for **Better-UI**.

## Questions

**Can I join a server without this mod?**
Yes. Better-UI is optional, and players with and without it can play together.

**Does it work on a server that does not have it?**
The chat features and the new look for shared menus do. The **U** menu does not; the game then says that Better-UI is not
available on this server.

**Why do I not see the emote and GIF picker?**
The picker appears on servers that offer their own emotes and GIFs. The button is to the right of the chat input. If your
server does not have it, GIFs and images that others post still show in chat.

**Does the game update the mod without asking?**
No. It only looks if there is a new version, and downloads it after you click **Update**. You can turn off this check in the
[settings](docs/configuration.md#updates).

**The game does not start. What now?**
Check that you use Minecraft 1.21.1 with NeoForge 21.1.268 or a newer 21.1 version, and that there is only one Better-UI
file in the `mods` folder. If it still fails, [open an issue](https://github.com/sennecools/Better-UI/issues) and add the
file `logs/latest.log`.

## For server owners and developers

- [Install Better-UI on a server](docs/server.md)
- [All settings, emotes and GIFs](docs/configuration.md)
- [Build from source](docs/building.md)

## License and credits

The code of Better-UI is under the [MIT License](LICENSE). The MIT License does **not** cover the third-party parts in the
jar, which keep their own licenses. The notices are in [THIRD_PARTY_LICENSES](THIRD_PARTY_LICENSES).

| Part | Source | License |
|---|---|---|
| WebP image reader | [TwelveMonkeys ImageIO](https://github.com/haraldk/TwelveMonkeys) 3.15.3 | BSD 3-Clause, with the extra notices in THIRD_PARTY_LICENSES |
| `noto_sans_medium.ttf` | [Noto Sans](https://github.com/notofonts/latin-greek-cyrillic) 2.015 | SIL Open Font License 1.1 |
| `mons.png` | Poke Ball item texture from [Cobblemon](https://gitlab.com/cable-mc/cobblemon) 1.8.4, cropped and enlarged | Mozilla Public License 2.0 |

`atm10.png` and `discord.png` are original drawings, covered by the MIT License. Poké Ball and Pokémon are trademarks of
Nintendo, Creatures Inc. and GAME FREAK inc. Discord is a trademark of Discord Inc. Better-UI is not an official product of
Nintendo, Discord, Cobblemon, All the Mods, Mojang or Microsoft.
