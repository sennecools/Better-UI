# Better-UI settings

Most settings are in the game: click the gear in the Better-UI menu, or open the mod list, select
Better-UI and click **Config**. They are saved in
`config/betterui-client.json` in your own game folder, which is created the first time you start the game. The
server has [its own file](server.md#emotes-stickers-and-gifs).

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
  "updateCheck": true,
  "apiBaseUrl": "",
  "emotesUrl": ""
}
```

| Key | What it does |
|---|---|
| `uiStyle` | The look: `minecraft_plus` uses the Minecraft font, `modern` uses a smooth font, and `vanilla` keeps the classic chat, tab list and names and ignores the six switches below it. The menus stay on in every style. |
| `chatHeads` | Shows player faces beside chat messages. |
| `rankBadges` | Shows rank and server badges with names. |
| `discordEmotes` | Shows Discord emotes in chat and turns on the picker for emotes, stickers and GIFs. |
| `inlineImages` | Shows linked GIFs and images in chat. |
| `chatAnimations` | Lets new messages slide and fade in. |
| `replyBanners` | Shows the quoted message above a reply. |
| `updateCheck` | Looks for a new version of Better-UI and tells you about it. Works in every style. |
| `apiBaseUrl` | The web address of the bot that provides the emotes, stickers and GIFs. Leave it empty to use the bot of the server you play on. |
| `emotesUrl` | Older setting with the full address of an emote list only. It is used only while `apiBaseUrl` is empty. Leave it empty. |

Close the game before you edit the file, because the game reads it only at startup. The switches must be `true` or `false`
without quotes. If the file contains a mistake, the game uses the default settings and writes a warning to `logs/latest.log`.

### Updates

Better-UI looks for a new version when you start the game, at most once every 6 hours. It also looks when you join a server
that has a newer version than you. You then see a message on the title screen, and one in chat after you join a world:

- **Update** downloads the new version to your `mods` folder. Restart the game to use it. The old file is removed the next
  time you start. If it stays, for example because Windows still uses it or you gave it another name, you can leave it
  there: the game starts the newest one.
- **Later** hides the message for one day.
- **Download** takes the place of **Update** when the game cannot write to the `mods` folder, or when the mod is not a
  normal file in it. It opens the download page.

Nothing is downloaded before you click. The file always comes from the
[releases of Better-UI on GitHub](https://github.com/sennecools/Better-UI/releases). A server cannot change that. The game
compares the file with the checksum that GitHub gives for it, and does not install it when it is different. GitHub gets no
information about you or your game, except the internet address that every website sees.

Turn off **Update Check** in the settings, or set `updateCheck` to `false`, if you do not want this.

### Emotes, stickers and GIFs

From version 3.2.1, a server can send its bot address to players, so most players do not have to change anything. To
always use another bot, change the `apiBaseUrl` line in the file to its public address, for example:

```text
"apiBaseUrl": "https://bot.example.org",
```

`https://bot.example.org` is only an example, so replace it with a real address. A path such as
`https://example.org/mybot` also works, and a `/` at the end is ignored. Better-UI adds the rest of the address itself:

| List | Address |
|---|---|
| Emotes | `<apiBaseUrl>/clanker/api/v1/emotes` |
| Stickers | `<apiBaseUrl>/clanker/api/v1/stickers` |
| GIF provider | `<apiBaseUrl>/clanker/api/v1/gifs/source` |
| GIFs of the bot itself | `<apiBaseUrl>/clanker/api/v1/gifs?limit=24&q=<search>` |

When both addresses are empty and the server sends none, Better-UI does not request any of these lists. With only `emotesUrl` set, it requests the
emotes but no stickers or GIFs.

From version 3.4.0, the picker can show GIFs from [Klipy](https://klipy.com). The bot then answers the GIF provider address
with `{"provider":"klipy","appKey":"<key>"}`. Every player's game receives this key, so use a Klipy app key and not a secret.

- **With a key,** your game asks `https://api.klipy.com` directly for trending GIFs and for what you type in the search box.
  A server or bot cannot change that address. Klipy gets the key and your search text, but not your player name or another
  ID of you. It does see your internet address, like every website.
- **Without a key,** or when Klipy does not answer, the picker shows the GIFs of the bot itself. A bot without a key answers
  `{"provider":null}`, and an older bot that does not know the address works too. This list has one page, so scrolling down
  does not load more.

Better-UI keeps pictures from Klipy in memory only and does not store them on your disk.

Chat can still load pictures from other sites: Discord, Tenor, Giphy and Klipy for images, avatars and emotes, and `mc-heads.net`
for the face of a player whose skin your game does not know. Turn off `inlineImages`, `discordEmotes` and `chatHeads`, or
use the `vanilla` style, if you do not want that.
