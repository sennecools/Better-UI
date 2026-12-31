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
  "autoUpdate": true,
  "menuAnimations": true,
  "apiBaseUrl": "",
  "emotesUrl": ""
}
```

| Key | What it does |
|---|---|
| `uiStyle` | The look: `minecraft_plus` uses the Minecraft font, `modern` uses a smooth font, and `vanilla` keeps the classic chat, tab list and names and ignores the six chat switches below it and `menuAnimations`. The menus stay on in every style. |
| `chatHeads` | Shows player faces beside chat messages. |
| `rankBadges` | Shows rank and server badges with names. |
| `discordEmotes` | Shows Discord emotes in chat and turns on the picker for emotes, stickers and GIFs. |
| `inlineImages` | Shows linked GIFs and images in chat. |
| `chatAnimations` | Lets new messages slide and fade in. |
| `replyBanners` | Shows the quoted message above a reply. |
| `updateCheck` | Looks for a new version of Better-UI and tells you about it. Works in every style. When it is off, nothing updates. |
| `autoUpdate` | Installs a new version when the game starts. Works in every style. |
| `menuAnimations` | Lets the menus move: cards slide in and lift, buttons press down, coins fly and numbers count. Not in the `vanilla` style. |
| `apiBaseUrl` | The web address of the bot that provides the emotes, stickers and GIFs. Leave it empty to use the bot of the server you play on. |
| `emotesUrl` | Older setting with the full address of an emote list only. It is used only while `apiBaseUrl` is empty. Leave it empty. |

Close the game before you edit the file, because the game reads it only at startup. The switches must be `true` or `false`
without quotes. If the file contains a mistake, the game uses the default settings and writes a warning to `logs/latest.log`.

### Notifications

On servers with Better-UI, **Notifications** in the settings has a switch for each kind of news. The server remembers your
choice. These switches also cover what Better-UI 4.2.0 draws on your screen:

| Switch | What it turns off |
|---|---|
| **Event pop-up** | The title, sounds and countdown of an event |
| **Event bar** | The bar at the top during an event |
| **Level-up pop-up** | Your new level, on screen and in chat |
| **Level-up effects** | The level-up sound and fireworks, also those on your screen |
| **Sales in your shop** | Who bought what, and what you earned |
| **Buy orders** | Items that arrived for your order |
| **New inbox items** | The notice for a new item; you still hear about it when you join |
| **Daily reward** | The reminder that your reward is ready |
| **Trade requests**, **Coinflip invites**, **Game invites** | The notice for a request or invite |

**Only the important ones** turns all of these off for now.

### Server settings

A dedicated server creates `config/betterui-server.json` when it first starts. Restart the server after a change.

```json
{
  "apiBaseUrl": "",
  "downloadReminder": false,
  "networkName": "",
  "websiteUrl": "",
  "patreonUrl": "",
  "discordUrl": ""
}
```

| Key | What it does |
|---|---|
| `apiBaseUrl` | The address of the bot with the emotes, stickers and GIFs, sent to players. |
| `downloadReminder` | Reminds players without the current mod to install or update it. See [the server guide](server.md#remind-players-to-install-or-update-the-mod). |
| `networkName` | The name in the welcome for joining players, at most 32 characters. Empty turns the welcome off. |
| `websiteUrl` | The **Visit our website** line in the welcome. Empty leaves it out. |
| `patreonUrl` | The **Support us on Patreon** line, below the website. Empty leaves it out. |
| `discordUrl` | Optional: the **Join our Discord** line, last. Empty leaves it out, for example when players are already in your Discord before they join. |

The four addresses must start with `https://` and use a public domain name. An existing file needs the welcome keys added
by hand.

### Updates

Better-UI installs a new version while the game starts, before the mods load, so that start already uses it. A small file
does this: `betterui-updater.jar`, which Better-UI puts in your `mods` folder the first time you reach the title screen.

- Without an answer from GitHub the game starts after about 3 seconds with the version you have. A download gets 20 seconds.
  After a start that had to wait too long, the next starts do not try it for a day. You can still update in the game.
- A version that needs a newer NeoForge is skipped until you update NeoForge or another version comes out.
- **A new version is on trial until you reach the title screen, the multiplayer screen or a server.** If that does not
  happen, the next start goes back to the version you had. The game cannot tell a crash from a player who closed the game
  while it loaded. So it tries that version once more after a day. If it fails again, it waits for a newer one.
- The old file is kept in the folder `mods/betterui-updater` during the trial, and deleted after it.
- Nothing happens when the game cannot write to the `mods` folder, or while another game that uses the same folder is open.
- A server never updates itself, even if `betterui-updater.jar` is in its `mods` folder.

The game also looks for a new version when you open the multiplayer screen or join a server, at most once every 10 minutes.
This never delays joining. If there is one, the game asks before you join a server:

- **Update and close** downloads the new version and closes the game. Start it again to use it.
- **Join anyway** joins, and does not ask again until you restart the game.

You also see a message on the title screen, with **Update** and **Later**. **Later** hides all messages for one day.
**Download** takes the place of **Update** when the game cannot write to the `mods` folder, or when the mod is not a normal
file in it. It opens the download page.

The file always comes from the [releases of Better-UI on GitHub](https://github.com/sennecools/Better-UI/releases). A server
cannot change that. The game compares the file with the checksum that GitHub gives for it, and does not install it when it is
different. GitHub gets no information about you or your game, except the internet address that every website sees.

Turn off **Update Automatically**, or set `autoUpdate` to `false`, to only get the messages. This also removes
`betterui-updater.jar`, and with it the way back: if a version that you installed in the game does not start, delete its file
from the `mods` folder yourself. The version you had is still there. Turn off **Update Check**, or set `updateCheck` to `false`, and Better-UI never looks for updates.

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
