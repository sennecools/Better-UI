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
| `apiBaseUrl` | The web address of the bot that provides the emotes, stickers and GIFs. Leave it empty to use the bot of the server you play on. |
| `emotesUrl` | Older setting with the full address of an emote list only. It is used only while `apiBaseUrl` is empty. Leave it empty. |

Close the game before you edit the file, because the game reads it only at startup. The switches must be `true` or `false`
without quotes. If the file contains a mistake, the game uses the default settings and writes a warning to `logs/latest.log`.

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
| GIFs | `<apiBaseUrl>/clanker/api/v1/gifs?limit=24&q=<search>` |

When both addresses are empty and the server sends none, Better-UI does not request any of these lists. With only `emotesUrl` set, it requests the
emotes but no stickers or GIFs.

Chat can still load pictures from other sites: Discord, Tenor and Giphy for images, avatars and emotes, and `mc-heads.net`
for the face of a player whose skin your game does not know. Turn off `inlineImages`, `discordEmotes` and `chatHeads`, or
use the `vanilla` style, if you do not want that.
