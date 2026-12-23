# Better-UI

Better-UI gives Minecraft a cleaner player menu and a richer chat. Press **U** to see your daily progress, events,
levels, coins, block limits, random teleport and server speed in one place, and see player faces, rank badges, emotes
and images in chat. It works best when it is installed on **both** the server and your own game, but neither side is
required to have it: with the mod only in your game you get the chat features and restyled chest menus on any server,
and with the mod only on the server players without it can still join and get a clickable text summary from `/ui`.

**Minecraft 1.21.1** · **NeoForge 21.1.268 or newer (21.1.x)** · **Java 21**

The menu shows information from other mods on the server, and leaves out what is not installed: Better-Events,
Better-Leveling, SimpleEconomy, Better-Limits, Better-RTP and Better-LagWatch. All of them are optional.

## Installation

1. Install [NeoForge](https://neoforged.net/) 21.1.268 or a newer 21.1 version for Minecraft 1.21.1.
2. Put `betterui-neoforge-1.21.1-<version>.jar` in the `mods` folder of your game, and in the `mods` folder of the server
   if you run one. Do not use the file that ends in `-sources.jar`.
3. Start the game, join a server and press **U**. You can pick another key in the game's Controls settings.

## Configuration

Most settings are in the game: open the mod list, select Better-UI and click **Config**. They are saved in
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
