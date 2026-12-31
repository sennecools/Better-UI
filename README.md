# Better-UI

[![Release](https://img.shields.io/github/v/release/sennecools/Better-UI?label=version&color=blue)](https://github.com/sennecools/Better-UI/releases/latest)
![Minecraft 1.21.1](https://img.shields.io/badge/minecraft-1.21.1-62B47A)
![Loader: NeoForge](https://img.shields.io/badge/loader-NeoForge-F16436)
[![CI](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml/badge.svg)](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

Better-UI adds a player menu and a richer chat to Minecraft on NeoForge. Press **U** to open **Home** and check
your level, today's challenges and the next event.

**[Download the latest version](https://github.com/sennecools/Better-UI/releases/latest)**

![Home with your character and level](docs/screenshots/home.png)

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

To remove the mod, delete the file. Also delete `betterui-updater.jar` and the folder `betterui-updater`, which it adds
itself.

### Update

From version 4.2.0, Better-UI updates itself: a normal start of the game already runs the newest version. If a new version
comes out while you play, the game asks you once before you join a server. Click **Update and close** and start the game again.

If a new version does not get to the title screen, the next start goes back to the version you had. Turn off **Update
Automatically** in the [settings](docs/configuration.md#updates) to choose the moment yourself.

Do you have an older version, or do you see **Download** instead of **Update**? Then update by hand: close the game,
delete the old Better-UI file from the `mods` folder and put the new one there.

## Features

### Player menu

Servers with Better-UI choose which pages to offer. The layout stays the same at every GUI scale. Increasing the scale
makes the menu bigger until it fills the available space.

| Today | Wardrobe |
|---|---|
| ![Daily challenges and login streak](docs/screenshots/today.png) | ![Wardrobe with a character preview](docs/screenshots/wardrobe.png) |
| **Level** | **Events** |
| ![Level progress and upcoming rewards](docs/screenshots/level.png) | ![Event countdown and prizes](docs/screenshots/events.png) |

Pick a title, badge, name color or trail in the Wardrobe. With Better-Leveling 1.4.0 it also has a **Chat** tab for the
color of your messages and a **Plate** tab for a plate behind your name. A colored name keeps its colors on the plate.
Players without Better-UI see the chat color, but not the plate. Open Events during a game to see live scores. You can also
check block limits and server performance. Commands such as `/today` and `/dailies` open the same style of menu.

### Shops, trading and travel

Browse the market, collect purchases from your inbox or claim a daily reward. To swap items and coins directly,
type `/trade <player>`. Both players must confirm before anything moves.

With SimpleEconomy 2.5.0 or newer on the server, swords or tools of the same kind and price in one shop share one card.
Open it to compare their enchantments and buy the one you want.

Point at a shop offer to see the item with its mod and effects, the price, the stock, the seller and what a click does.
Hold **Shift** for the normal item tooltip.

| Shop | Economy |
|---|---|
| ![Marketplace listings and prices](docs/screenshots/shop.png) | ![Coin balance and economy menu](docs/screenshots/economy.png) |
| **Trade** | **Random teleport** |
| ![Two players' trade offers](docs/screenshots/trade.png) | ![Cherry Grove and its 10-coin teleport price](docs/screenshots/rtp.png) |

Open **RTP** to pick a biome or structure. If the trip costs coins, Better-UI shows the price and asks you to confirm.

### Games

Type `/games` to pick Coinflip, Pig race or Connect four. You can play Connect four for free or for coins.
Trading, Pig race and Connect four need SimpleEconomy 2.4.0 or newer on the server.

| Games | Pig race |
|---|---|
| ![Coinflip, Pig race and Connect four](docs/screenshots/games.png) | ![Four pigs racing for a 150-coin pot](docs/screenshots/game.png) |

### Notices and level-ups

With SimpleEconomy 2.6.0 on the server, sales, buy orders, new inbox items, your daily reward, trade requests and game
invites slide in at the top right. At most three show at once, and they wait while a menu is open. With Better-Leveling
1.4.0, a new level and what you unlocked appear above the crosshair for a few seconds, in the colors of your level-up
effect or in gold. A milestone level also shows its rewards, without repeating their coins above the hotbar, and every
25th level adds big fireworks unless you turned off **Level-up effects**.

Gold notices show rewards and deliveries. Blue notices show invitations. The frames come from the game's Advancements
screen, so your resource pack can change them. Details such as stock left and time to answer appear when the server
provides them. An invitation can stay open after its notice slides away. You can still answer it in chat until it expires.

An invitation shows the keys to accept or decline it, **Y** and **N** unless you change them in Controls. They work only
while the notice is on screen with no menu or chat open, and answer the notice on top. A key press alone never spends
coins: an answer that costs coins first opens the confirm screen.

### Events

With a version of Better-Events on the server that supports it, a running event has its own bar at the top. The bar shows
the time left, and a box below it opens when your score or place changes and near the end. When the event ends you see
the result. Players without Better-UI, or with an older version, keep the boss bar and title.

### Chat and player list

- Player faces next to messages
- Rank badges in chat, in the player list, in the Wardrobe and above players
- Your equipped badge cosmetic after the rank badge in chat, in the player list and in the Wardrobe
- The icon of the server or Discord before every player's chat line
- A welcome with the server's name and links to its website, Patreon page and, if set, Discord, on servers that set one up
- Level-up messages in their own colors, and item and coin icons in server messages
- Chat colors and animated name plates from the Wardrobe
- A player list grouped per server, with a color for each server and the same name plates as chat
- Your whole look above your head: level star, rank, badge, title, name color and name plate
- GIFs and images in the chat itself, and a still picture for many Discord videos
- A picker for GIFs, stickers and emotes, with GIF search and trending GIFs, on servers that offer it
- Discord messages with the sender's picture, emotes, replies and reactions

![Chat with player faces, rank badges, emotes and a GIF, next to the GIF picker](docs/screenshots/chat.png)

![Player list with rank badges and playtime](docs/screenshots/tablist.png)

In **Minecraft+** and **Modern**, the player list has one group per server, with your own server first, and shows
heads, ranks, playtime and ping. The server's text above and below the list stays as it is. With many players the list
adds columns and then makes itself smaller, so that everyone fits.

The name above a player shows the same line as the Wardrobe, Home and the player list. It follows the normal rules for
name tags: it has the same view distance, sneaking, invisibility and team settings still hide it, it is dim behind blocks,
and your own name stays hidden in first person. Name plates there need Better-Leveling 1.4.0 and Better-TabList 1.12.0 on
the server, with `show_cosmetics` on. If a plate is off or unknown, the name looks as it did before. The **Vanilla** style
keeps the normal name tags, and with `chatAnimations` off the plate does not move. Players without Better-UI see no change.

## Settings

Click the gear in the menu to change the look or turn features off. You can choose between three styles:

| Style | Look |
|---|---|
| **Minecraft+** | Minecraft font, with all chat features. This is the default. |
| **Modern** | Smooth font, with all chat features |
| **Vanilla** | The normal Minecraft chat and player list. The new menus stay on, without movement. |

**Menu animations** is on by default in Minecraft+ and Modern. Turn it off to have every menu in place at once.

On servers with Better-UI, open **Notifications** to turn alerts for events, level-ups, shop sales, trade requests
and game invites on or off. Private messages, restart warnings, refunds and replies to your actions always stay on.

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
Yes, when the game starts, and only from the releases of Better-UI on GitHub. You can turn this off with **Update
Automatically** in the [settings](docs/configuration.md#updates). Turn off **Update Check** and it does not look for new
versions at all.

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
