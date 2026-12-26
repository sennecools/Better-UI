# Better-UI

[![CI](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml/badge.svg)](https://github.com/sennecools/Better-UI/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/sennecools/Better-UI?label=version&color=blue)](https://github.com/sennecools/Better-UI/releases)
![Minecraft 1.21.1](https://img.shields.io/badge/minecraft-1.21.1-62B47A)
![Loader: NeoForge](https://img.shields.io/badge/loader-NeoForge-F16436)
![Side: client and server](https://img.shields.io/badge/side-client%20%26%20server-4FACFE)
[![License: MIT](https://img.shields.io/badge/license-MIT-lightgrey)](LICENSE)

Better-UI gives Minecraft a cleaner player menu and a richer chat. Press **U** to see your character, daily progress,
events, block limits and server speed in one place, and see player faces, rank badges, emotes and images in chat.

| | |
|---|---|
| **Minecraft** | 1.21.1 |
| **Mod loader** | NeoForge 21.1.268 or a newer 21.1.x |
| **Java** | 21 |
| **Required mods** | None |

## Screenshots

The Home and Wardrobe pictures are from 3.1.0. Version 3.2.0 has a calmer menu with fewer boxes and accent colors, and
adds trail previews that are not in these pictures.

**Home** shows your character with its trail, your level, the live event and your coins. The trail, event, level and coins
come from the optional companion mods.

![Home tab in game: a 3D Steve with a crown and gradient name, a live Scavenger Hunt with the time left, and progress to level 64](docs/screenshots/home.png)

**Wardrobe** previews a cosmetic, such as a name gradient or a trail, on your 3D character before you equip or buy it.

![Wardrobe tab in game: the Sunset name gradient previewed on a 3D Steve, next to equipped, owned, priced and locked gradients](docs/screenshots/wardrobe.png)

**Chat and tab list** show rank badges, gradient names, player faces, Discord messages, emotes and reactions. The players
and messages here are samples.

![Chat and tab list in game: Steve, Alex and Noor with Owner, Admin and Mod badges, emotes in chat, a Discord reply and reaction counts](docs/screenshots/chat-tablist.png)

## Where to install it

Better-UI works best on **both** the server and your own game, but neither side requires it.

| Installed on | What you get |
|---|---|
| Both | Everything below |
| Only your game | The chat features on any server, and restyled chest menus. The **U** menu needs the mod on the server. |
| Only the server | Players can still join without the mod, and `/ui` gives them a clickable text summary in chat |

## Features

### The menu

Eight screens share one navigation bar. The other mods they use are all optional. When one is missing, its screen says
that it is not available on this server, or its button in the bar does nothing.

| Screen | What it shows | Uses |
|---|---|---|
| Home | Your character in 3D with its trail, the live event or next teleport, today's progress and your next level | All of the mods below |
| Today | Login streak, daily XP and challenges, which you can track or reroll. Longer challenge texts stay readable | Better-Leveling, SimpleEconomy |
| Wardrobe | Titles, badges, name gradients, trails, messages and level-up bursts. Titles, badges, names and trails can be previewed on your 3D character before you equip them | Better-Leveling |
| Shop | The marketplace and player shops, with search and a Buy button | SimpleEconomy |
| RTP | Random teleport, with a picker for destinations | Better-RTP |
| Events | The running event with its top players, or the countdown to the next one | Better-Events |
| Limits | How many limited blocks you have placed, and where | Better-Limits |
| LagWatch | Server speed, and what costs the most in your own base | Better-LagWatch |

Trails are drawn with their own particle sprites, on your character in Home and Wardrobe and on the Wardrobe cards. Home
shows the trail you have equipped, which needs Better-UI 3.2.0 on the server too. The Wardrobe reads the particle id from
the first lore line of the trail's item. A card shows the item icon and name instead when the particle is unknown, comes
from another mod or needs extra settings. Level-up effects have a burst preview, and longer messages stay readable.

The other chest menus of SimpleEconomy and Better-Leveling, such as the inbox and coinflip, get the same look. Use the
**Classic view** and **Better view** buttons to switch a chest menu between the normal and the restyled screen.

### Chat

- Player faces beside messages, and rank badges in chat, in the tab list and above players.
- Discord emotes, stickers and GIFs, with a searchable picker, favorite GIFs and `:name` suggestions while you type.
- Linked images and GIFs shown in the chat itself.
- Reply banners, reactions, and messages that slide and fade in.
- Live Discord edits and reactions, when the server also runs Better-Discord-Link.

### Three styles

| Style | Look |
|---|---|
| **Modern** | A smooth font, with all chat features |
| **Minecraft+** (default) | The Minecraft font, with all chat features |
| **Vanilla** | The classic chat, tab list and names. The menus stay on. |

## Quick start

1. Install [NeoForge](https://neoforged.net/) 21.1.268 or a newer 21.1 version for Minecraft 1.21.1.
2. Get `betterui-neoforge-1.21.1-<version>.jar` from the [releases page](https://github.com/sennecools/Better-UI/releases),
   or [build it yourself](#building-from-source).
3. Put it in the `mods` folder of your game, and in the `mods` folder of the server if you run one.
4. Start the game, join a server and press **U**. You can pick another key in the game's Controls settings.

## Configuration

Most settings are in the game: click the gear in the Better-UI menu, or open the mod list, select
Better-UI and click **Config**. They are saved in
`config/betterui-client.json` in your own game folder, which is created the first time you start the game. The server has
no Better-UI config.

These are the default settings. You can copy them as they are:

```json
{
  "uiStyle": "minecraft_plus",
  "chatHeads": true,
  "rankBadges": true,
  "discordEmotes": true,
  "inlineImages": true,
  "chatAnimations": true,
  "replyBanners": true,
  "apiBaseUrl": "",
  "emotesUrl": ""
}
```

| Key | What it does |
|---|---|
| `uiStyle` | The look: `minecraft_plus` uses the Minecraft font, `modern` uses a smooth font, and `vanilla` keeps the classic chat, tab list and names and ignores the six switches below. The menus stay on in every style. |
| `chatHeads` | Shows player faces beside chat messages. |
| `rankBadges` | Shows rank and server badges with names. |
| `discordEmotes` | Shows Discord emotes in chat and turns on the picker for emotes, stickers and GIFs. |
| `inlineImages` | Shows linked GIFs and images in chat. |
| `chatAnimations` | Lets new messages slide and fade in. |
| `replyBanners` | Shows the quoted message above a reply. |
| `apiBaseUrl` | The web address of the bot that provides the emotes, stickers and GIFs. Ask your server owner for it. Leave it empty if you have none. |
| `emotesUrl` | Older setting with the full address of an emote list only. It is used only while `apiBaseUrl` is empty. Leave it empty in a new setup. |

Close the game before you edit the file, because the game reads it only at startup. The switches must be `true` or `false`
without quotes. If the file contains a mistake, the game uses the default settings and writes a warning to `logs/latest.log`.

### Emotes, stickers and GIFs

To use a bot, change the `apiBaseUrl` line in the file to the bot's public address, for example:

```text
"apiBaseUrl": "https://bot.example.org",
```

`https://bot.example.org` is only an example, so replace it with a real address. A path such as
`https://example.org/mybot` also works, and a `/` at the end is ignored. Better-UI adds the rest of the address itself:

| List | Address |
|---|---|
| Emotes | `<apiBaseUrl>/clanker/api/v1/emotes` |
| Stickers | `<apiBaseUrl>/clanker/api/v1/stickers` |
| GIFs | `<apiBaseUrl>/clanker/api/v1/gifs?limit=24&q=<search>` |

When both addresses are empty, Better-UI does not request any of these lists. With only `emotesUrl` set, it requests the
emotes but no stickers or GIFs.

Chat can still load pictures from other sites: Discord, Tenor and Giphy for images, avatars and emotes, and `mc-heads.net`
for the face of a player whose skin your game does not know. Turn off `inlineImages`, `discordEmotes` and `chatHeads`, or
use the `vanilla` style, if you do not want that.

## Commands and permissions

| Command | What it does | Needs the mod on | Who can use it |
|---|---|---|---|
| `/ui` | Opens the menu, or shows a summary in chat if your game does not have the mod | Server | Every player |
| `/ui <tab>` | Opens one tab: `overview`, `today`, `events`, `progress`, `limits` or `lagwatch` | Server | Every player |
| `/ui showcase chat` | Prints example chat messages that only you can see | Your game | Every player |
| `/ui showcase tab on` | Adds example players to your own tab list | Your game | Every player |
| `/ui showcase tab off` | Removes those example players | Your game | Every player |

Better-UI has no permission nodes of its own. Buttons in the menu follow the rules of the mod they belong to, so a player
cannot do more through the menu than through that mod's commands. Operators (level 2 or higher) also see the server-wide
Better-LagWatch details and a link to its dashboard.

## Building from source

You need Git and JDK 21.

```sh
git clone https://github.com/sennecools/Better-UI.git
cd Better-UI
./gradlew build
```

On Windows, use `gradlew.bat build`. This also runs the tests. The mod is
`build/libs/betterui-neoforge-1.21.1-<version>.jar`; the file that ends in `-sources.jar` is not the mod.
Use `./gradlew runClient` or `./gradlew runServer` to try it in a development game or server.

Pushing a tag that starts with `v` builds the mod and publishes it as a GitHub release. The jar is named after
`mod_version` in `gradle.properties`, so set that to the same version as the tag first.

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
