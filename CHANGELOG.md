# Changelog

Notes for older versions are on the [releases page](https://github.com/sennecools/Better-UI/releases).

## 4.3.0

- **Menus that move.** The window and its cards slide into place, what you point at lifts and lights up, buttons press
  down, and tabs and pages change smoothly. Clicks work from the first moment.
- **See what happens.** Coins fly to and from your balance while it counts, bars fill, a finished challenge flashes and
  what you equip pops. **Bought!** shows only after the server confirms a purchase, and a refusal shakes the button.
- **Your choice.** Turn off **Menu animations** in the settings to have everything in place at once. The Vanilla style
  has none.
- **Your whole look above your head.** The name above a player now shows the same line as the Wardrobe, Home and the
  player list: level star, rank, badge, title, name color or gradient, and name plate. It hides and dims as normal name
  tags do, and your own stays hidden in first person.

Name plates above players need Better-Leveling 1.4.0 and Better-TabList 1.12.0 on the server, with `show_cosmetics` on.
Without a plate the name looks as it did before.

## 4.2.0

- **Always up to date.** A normal start of the game now installs the newest Better-UI before the mods load, so you play
  with it right away. Without a connection the game starts as usual.
- **A way back.** If a new version does not reach the title screen, the next start uses the version you had.
- **Asked before you join.** If a new version comes out while the game is open, you see it before you join a server, with
  **Update and close** and **Join anyway**. It takes the place of the message in chat.
- **Your choice.** Turn off **Update Automatically** in the settings to update when you want. With **Update Check** off,
  nothing looks for updates.
- **See an offer at a glance.** Point at a shop offer for a card with the item, its mod and effects, the price, the stock,
  the seller and what a click does. Hold Shift for the normal item tooltip.
- **News in the top right.** Sales, buy orders, new inbox items, your daily reward, trade requests and game invites slide
  in there, at most three at once. They wait while a menu is open. The frames match your Advancements screen.
  A blue bar counts down the time left to answer an invitation when the server supplies its expiry.
- **Answer with a key.** Press **Y** to accept or **N** to decline the invitation on top, while no menu or chat is open.
  The notice shows your keys, which you can change in Controls, and a shared key does nothing else on that press. An answer
  that costs coins first opens the confirm screen.
- **A new level-up.** Above the crosshair the letters tumble in, experience orbs fly to the number and your new level
  knocks the old one away, followed by what you unlocked. It takes the colors of your level-up effect, or gold without
  one; very dark colors are made lighter.
- **Milestone levels.** The **MILESTONE** letters land between two diamonds in your effect colors. Each reward
  gets a card, with "+n" for those
  that do not fit. Coins shown on a card are not repeated in the small text above the hotbar. Every 25th level adds big
  fireworks and a harder slam, other milestones one small burst. Turning off **Level-up effects** still hides the
  fireworks. Several levels at once become one animation with the rewards added up.
- **A new event bar.** An event starts with a tumbling title, its icon and the first prize, which flies up and becomes
  the bar. The bar itself is the time left. A box below it opens at the start, when your score or place changes and in
  the last seconds. It fits the event: the leader and your place, a list with ticks, the question or letter tiles. The
  last ten seconds are red, and an event ends with the top three and their prizes, or the result that fits it. Boss bars
  move below it, and your event notification choices still apply. Players without Better-UI, or with an older version,
  keep the boss bar and title.
- **Servers in the player list.** Players are grouped per server with their rank, playtime and ping, in the order the
  server gives them, and each server has its own color. The server's text above and below the list stays. **Vanilla** keeps
  the normal list.
- **Name plates in the player list.** Plates look and move there as they do in chat, for players on every server in the
  list. A plate gets shorter or goes before a name is cut off. A player on a server that does not send plates yet has none.
- **New rank badges.** Badges are as high as a capital letter, in two tones, and Owner and Insanium wear a ribbon. Now
  and then a glint runs over those two and over names with a gradient color. Chat, the player list and the Wardrobe show
  the same badges, and a rank Better-UI does not know gets a plain one.
- **Your badge cosmetic.** The small round icon is now only the badge you equipped. It follows the rank badge in chat, the
  player list and the Wardrobe.
- **A welcome when you join.** A server can show its name in large gold letters, with **Visit our website** and **Support us
  on Patreon** lines you can click. A **Join our Discord** line can follow them. Players without the mod get the same texts
  in the same order. It is off until the server owner sets `networkName`, and optionally `websiteUrl`, `patreonUrl` and
  `discordUrl` (all `https`), in `config/betterui-server.json`.
- **Clearer chat lines.** Every player line starts with the icon of its server or Discord, your own server included.
  "Alex reached Level 25" gets its own colors and an experience bottle, the line that starts an event has an icon and
  **Open**, and server messages can show item and coin icons.
- **Discord messages line up.** The Discord icon stands in the same column as the server icons, followed by the round
  profile picture and the name. A reply reads "Robin to Zuri", with "to Zuri" in grey.
- **Your own look in chat.** The Wardrobe has two new tabs, **Chat** for the color of your messages and **Plate** for a
  plate behind your name, both with a preview. The plates have their own shapes that move slowly: Amethyst crystals,
  Ocean waves, Ember flames, an Emerald gem and a Royal gold frame. Other plates get a plain shape in their own colors.
- **Your name color on a plate.** A white name keeps the bright plate. A colored or gradient name keeps its colors on a
  deeper version of the same plate, made lighter only when it would be hard to read.

Updating by itself starts with the first update after this version.

The welcome needs Better-UI 4.2.0 on the server. The notices and the icons in chat need SimpleEconomy 2.6.0, and the new
level-up and the two Wardrobe tabs need Better-Leveling 1.4.0. The event bar needs a version of Better-Events on the
server that supports it. Without these, everything else works as before.

## 4.1.0

- **More of the market at once.** In a large window, such as 1440p or 4K at full screen, the marketplace shows 20 listings
  instead of 12. Your GUI scale makes no difference, and at 1080p nothing changes.
- **Choose the one you want.** Several swords or tools with the same price in one shop share one card, which says how many
  are for sale. Open it to see each item with its own enchantments and name.
- **Buy one item in fewer steps.** An item that is sold one at a time has a **Buy** button and no amounts to pick. You still
  confirm the price first.
- **Sell one item with only a price.** **Sell an item** and **Manage listing** no longer show amounts for such an item. You
  set the price, or take the item out again.
- **Pages turn in order.** Going back to an earlier part of a long list now opens its last page instead of its first.

Choosing between items and buying or selling them one at a time need SimpleEconomy 2.5.0 on the server. On older servers
the shop works as before. The larger market and the page turning work on every server.

## 4.0.1

- **Everything under Shop.** The Shop tab now opens the overview with the market, your own shop, your inbox, the daily
  reward and the games. It used to go straight to the market.

## 4.0.0

A new number for the whole new interface: every screen was drawn again, and trading and the games are new. The notes of
3.9.0 below have the details.

- **A clearer top bar.** The red button closes the menu, and the settings have a real gear on their own button.
- **Coins at a glance.** The top bar shows a coin with your amount instead of the word.

## 3.9.0

- **Trade with other players.** Type `/trade <player>`. They accept in chat, and only then the trade opens. You both see
  what you give and what you get, and nothing moves until you both confirm.
- **Two new games.** Back a pig in the race, or play Connect four against a friend for coins or for free. Coinflip has
  its own table now, and you find all three under Games.
- **The whole economy in pictures.** The market, buying and selling, buy orders, your inbox, transactions and admin shops
  all have a new look. You see what you pay, what you get and what is left before you confirm.
- **Every screen works the same way.** Back is always at the bottom left and pages turn at the bottom right. Titles, buttons
  and prices have the same size and colour everywhere, and an amount is never cut off.
- **The same screen at every size.** A larger GUI scale simply makes the menu bigger, until it fills your window. It no
  longer turns into another layout that you have to scroll.
- **Clear rewards.** Prizes and prices say "500 coins" and "250 XP", with a real coin and experience orb beside them.
- **Pictures from the game itself.** Climb your levels over floating blocks in the End, see the events on a stage and
  every destination before its own wall. Your streak burns with real fire.
- **Your coins stay up to date.** The amount at the top changes about two seconds after you pay or get paid in a menu.
- **Your daily reward.** `/daily` shows your streak, what you get today and what comes next.
- **Level and settings.** Your level shows what you unlock next, and the settings are easier to read.
- **More notification switches.** Trade requests and game invites can be turned off under Notifications.

Trading and the new games need SimpleEconomy 2.4.0 on the server. Without Better-UI they work in a chest menu. Older
servers keep their own menus.

## 3.8.0

- **Straight to your quests.** `/dailies` and `/today` open the same quest page as Home. It also tells you when progress
  is paused, when a pinned challenge is hidden and when you have used your swaps.
- **Travel you can see first.** Pick a biome or structure, see where you go and what it costs, and confirm before you
  spend coins. Home checks the price again when a free trip has become paid.
- **Your limits on a map.** See where your limited blocks stand on a map of the land around you. In the Nether and the End
  a plain grid is shown, so nothing underground is given away.
- **LagWatch in plain words.** See how the server is doing and which parts of your base cost the most.

The quest commands and the price check need Better-UI 3.8.0 on the server. Older servers keep their own menus.

## 3.7.0

- **Home in pictures.** See your character, the event that is running, your challenges of today and what your next
  levels unlock.
- **Today at a glance.** Every challenge has its own picture, progress and reward. Swapping one shows the price first,
  asks you to confirm and warns you when you would lose progress.
- **A new Events tab.** Big pictures show what can come next and a large clock counts down to it. During an event you
  see what to do, how long is left, who is ahead and what you can win.
- **Points events.** See your points, your place and how many points you need for the next place. Afterwards you see how
  you did and what you earned. Quizzes and lists show everybody who won side by side.
- **Keyboard and narrator.** You can move through these screens with the keyboard and hear what each control does.

Places and prizes in points events need Better-Events 1.3.0 on the server. Older servers keep their own goals.

## 3.6.0

- **Choose your notifications.** Open the gear menu and select Notifications. You can hide event pop-ups, mute level-up
  effects, or turn off shop sale messages and daily reward reminders. Each server remembers your choices.
- **Only the important ones.** This switch mutes all optional notices. You can turn individual notices back on while
  it’s active. Turn it off to restore your earlier choices.
- Private messages, restart warnings, refunds and replies to your commands and clicks always stay on.

The page needs Better-UI 3.6.0 on both the client and the server. Each supported server mod adds its own switches,
starting with Better-Events 1.2.0, Better-Leveling 1.3.0, SimpleEconomy 2.3.0 and Better-Limits 1.2.0.
Older servers keep their existing behavior.

## 3.5.1

- **Manage a listing at a glance.** See what buyers get and what they pay, and click either one to change it. Your shop
  and your own items lie side by side: pick an amount and move stock in or out.
- **My shop with pictures.** Every listing is a card with its item, amount, price and how many purchases are left. A
  listing that is almost empty turns orange, and a sold out one turns red. Free places are easy to spot.
- **No accidental clicks.** A quick double click no longer presses a button of the screen that opens next.

## 3.5.0

- **Clear shops.** A card shows how many items you get for the price. Every button says how many items you get and what
  they cost in total, and why something is not possible. Selling goes step by step, with a short summary of your offer.
- **Clear events.** The Events tab says what to do, how far you are, what everybody who reaches the goal gets and how
  long is left. Answer word and quiz rounds there, so nobody sees your answer.
- **Titles and badges everywhere.** Your earned badge stays visible beside your title in chat and the tab list, also
  with a crown. Names above players show their badge, title and gradient too.
- **Readable tab list.** In a crowded tab list, long titles get shorter before player names do.
- **Nothing on top of the text.** Buttons of other mods, such as the sort buttons of Inventory Tweaks, no longer cover
  Better-UI screens.

The new shops, events and tab list need the newest SimpleEconomy, Better-Events and Better-TabList on the server. With
older versions the screens keep working as before.

## 3.4.0

- **Find more GIFs.** Type in the GIF picker to search, or leave the search empty to see what is trending. On
  servers that offer it, your game searches Klipy directly. Other servers have their own list of GIFs.
- **See more from Discord.** Chat shows more of the pictures that people post in Discord, such as large screenshots, and
  a still picture for many videos. A file that chat cannot show stays a link.
- **Links first, pictures after.** A GIF from Discord can appear as a link right away. The picture then takes its place,
  without "(edited)" behind the message. This needs a server that supports it.
- **Lighter previews.** Chat loads a smaller preview of a Discord picture when there is one. Click it to open the
  original.
