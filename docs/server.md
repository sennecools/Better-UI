# Better-UI on a server

Put the same jar in the `mods` folder of the server and restart it. The server needs Minecraft 1.21.1, NeoForge 21.1.268 or
a newer 21.1 version, and Java 21. No other setup is needed.

| Installed on | What players get |
|---|---|
| Server and client | The **U** menu, all screens the server supports, and all chat features |
| Client only | The chat features and restyled chest menus. The **U** menu needs the mod on the server. |
| Server only | Players can join without the mod, and `/ui` gives them a clickable text summary in chat |

## Screens and the mods they use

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

Live Discord edits and reactions in chat need Better-Discord-Link on the server.

## Emotes, stickers and GIFs

Players get the emote, sticker and GIF picker when the server gives them the address of a bot that provides these lists.
Better-UI creates `config/betterui-server.json` the first time the server starts. Enter the public address there and restart
the server:

```json
{
  "apiBaseUrl": "https://bot.example.org",
  "downloadReminder": false
}
```

The address must start with `https://` and use a public domain name. Every player with Better-UI 3.2.1 or newer can see it.
Older versions need the address in the [player's own settings](configuration.md#emotes-stickers-and-gifs), which also lists
the addresses that the bot has to answer.

## Remind players to install or update the mod

Set `downloadReminder` to `true` in the same file and restart the server. Players without Better-UI then get a chat message
one minute after they join, with a **Download** link and a **Dismiss** button. **Dismiss** hides the message for 7 days.
Players who ignore it see it at most once a day. The reminder is off by default and needs Better-UI 3.2.2 on the server.

With Better-UI 3.3.0 on the server, players with a version before 3.3.0 get the same message, but it says that their
Better-UI is out of date. Players with 3.3.0 or newer do not need it, because their game
[updates the mod itself](configuration.md#updates). The server only tells them which version it has, so that they hear about
a new version as soon as you use it. That also works when `downloadReminder` is off.

The server itself never updates by itself, also when `betterui-updater.jar` is in its `mods` folder: put the new jar in the `mods` folder, delete the old one and restart.

## Commands and permissions

| Command | What it does | Needs the mod on | Who can use it |
|---|---|---|---|
| `/ui` | Opens the menu, or shows a summary in chat if your game does not have the mod | Server | Every player |
| `/ui <tab>` | Opens one tab: `overview`, `today`, `events`, `progress`, `limits` or `lagwatch` | Server | Every player |
| `/ui dismiss` | Hides the download reminder for 7 days, when the server uses it | Server | Every player |
| `/ui update` | Opens the update screen, where you can install a new version | Your game | Every player |
| `/ui showcase chat` | Prints example chat messages that only you can see | Your game | Every player |
| `/ui showcase tab on` | Adds example players to your own tab list | Your game | Every player |
| `/ui showcase tab off` | Removes those example players | Your game | Every player |

Better-UI has no permission nodes of its own. Buttons in the menu follow the rules of the mod they belong to, so a player
cannot do more through the menu than through that mod's commands. Operators (level 2 or higher) also see the server-wide
Better-LagWatch details and a link to its dashboard.
