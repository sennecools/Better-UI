# Components

Every page is built from the same parts. The parts are in `Ui`, the places in `PageFrame`, the colours in `UiPalette`.
A page has no sizes, colours or buttons of its own for anything in this list. Change a part once and every page follows.

## Sizes

| Text | Scale | For |
|---|---|---|
| `Type.BODY` | 1 | labels, help, lists |
| `Type.HEADING` | 1.5 | the name of a card or a part of the page |
| `Type.TITLE` | 2 | the title of a page, an important number |
| `Type.HERO` | 3 | the title of a question or a result, the one number a page is about |

Text is never smaller than 1. A text that does not fit goes one size down, then to a shorter wording, then gets dots.
The one exception is the [wide small letters](#wide-small-letters), which are lower than the game's own letters.

Use `ShopArt.Icon.COIN` for the gold coin and `XP` for the game's experience orb, at whole pixel scales.
Keep the server's currency. Show “500 coins”, “1 coin” or “250 XP” beside the icon wherever it fits. Align digits in lists.
Equal cards or tiles in one row or list all write their amounts in the same form: make room for the words first, and only then drop the unit for all of them.
Use `TEXT` for key messages, `MUTED` for secondary text (at least 7:1 on `RAISED`) and `DISABLED` for unavailable actions.

| Button | Height | Padding | Text | For |
|---|---|---|---|---|
| `Button.SMALL` | 16 | 6 | 1 | in a card, a row of choices |
| `Button.NORMAL` | 20 | 8 | 1 | the bottom row, beside a title |
| `Button.LARGE` | 32 | 12 | 2 | the one main button and its counterpart |

A small window uses every button one step smaller. The width follows from the text, the height never does.

| Distance | Pixels | Between |
|---|---|---|
| `TIGHT` | 2 | lines and parts of one thing |
| `SMALL` | 4 | an icon and its text, buttons in one group |
| `NORMAL` | 8 | cards, the padding of a card |
| `WIDE` | 12 | groups |

## Parts

| Part | Use |
|---|---|
| `Ui.button` | with a `Look`: `PRIMARY` once per page, `QUIET` for the rest, `DANGER` when something is lost, `OFF` when it can't be used |
| `Ui.itemButton` | the same with an item as its picture |
| `Ui.back` | the way back |
| `Ui.card` | a panel with a `State`: plain, chosen, done, gold, changed, stopped or a field to fill in |
| `Ui.text` | one line of a `Type`, left, centred or right |
| `Ui.amount` | coins: such a number with a coin before it, and its unit when that fits |
| `Ui.amountExact` | the same with only the given wordings, for another currency: "4 gems", then "4" |
| `Ui.units` | the wording of a number beside an icon: "500 coins", "1 coin", "250 XP" |
| `Ui.number` | a price or an amount: whole or not at all, never rounded or cut |
| `Ui.fitting`, `Ui.wrap`, `Ui.fit` | a shorter wording, more lines, or dots, in that order |
| `Ui.pager` | the page number between two arrows; a view names the server's own page buttons with `MenuView.serverPage`. After a server page turn, forward lands on its first page here and back on its last |
| `Ui.toggle` | on or off |
| `MenuView.ownTooltip` | the tooltip of a slot is the view's `describe`, for when the item does not say what the card shows |
| `MenuView.tooltipSlot` | the container slot whose real item tooltip a cell shows, so enchantments and other stats stay visible |
| `MenuView.offerCard` | the `OfferTooltip` of a shop offer: the item with its mod, wear and effects, the price, stock and seller, and what a click does on this page. It stands clear of its card and the cursor, compact when room is short; Shift shows the normal item tooltip |
| `ShopArt.cube` | the head of a player who is a side of a scene; `ShopArt.head` is for lists |
| `NamePlates` | the plate behind a name: `readable` mixes a name color that is hard to read with white in steps until the contrast is at least 4, never letter by letter to white or black; `frame` takes that readable name and gives a colored one a deep inside and a white one the bright plate; `drawName` draws both the shadow and the letters at `TEXT_OFFSET` so the shadow stays behind the name. Chat, the player list, the Wardrobe, Home and the name above a player draw the same one. Each known plate has its own shape, others a neutral one in their two colors. Movement builds no textures per frame and stops when the chat line has faded |

## Shop listings

The marketplace and **Choose a variant** show 5x4 cards when the real window has room for GUI scale 3 at full size, and 4x3
otherwise. This follows the window in pixels, not the player's GUI scale. One player's shop and all other pages keep their grid.

SimpleEconomy 2.5.0 marks a listing with a line in its lore. Without these lines a listing looks and works as before.

| Line | What the page does |
|---|---|
| `Variants: N` | the card says "N for sale" and its button opens **Choose a variant** |
| `Sold one at a time` | the button says Buy. Buying, selling and managing show no amounts, no stock bar and no Add |

A variant that is gone is a barrier without a price. It is never a card and cannot be bought.

## Wide small letters

`Ui.small` draws the 5 pixel high letters of `BadgeFont` (W5), one GUI pixel per pixel, with a shadow, in one color or a
gradient. `Ui.smallWidth` gives their width. Use these capitals for short labels such as badges, notice titles,
server bars and the large first line of the tab list. Never write a sentence or an amount in them.

## Screens over the game

| Part | Rules |
|---|---|
| `NoticeOverlay` | Shows up to three notices below toasts, boss bars and effect icons. Menus, the player list and the debug screen hide them. With no menu or chat open, Y and N answer the top invitation. Players can rebind both keys. A paid invitation opens a confirmation screen. The server sends notices with `Notices.show`. |
| `LevelUpOverlay` | the level-up above the crosshair for a few seconds, in the colors of the level-up effect or gold. A milestone adds the word MILESTONE in the second effect color, two diamonds and cards for the rewards the server sends. Level-ups close together become one with their rewards added up, and one that a screen held back for 30 seconds is dropped |
| `TabList` | every style but `vanilla`; the server's header and footer as sent, one group per server, own server first. Header and rows take their tint from one accent per server, on a neutral dark panel. Name plates are shortened or dropped before a name is cut off. It adds columns, then lowers the rows, and only then shrinks the whole panel |

## Name above a player

`NameBadges.drawInWorld`, called from `EntityRendererMixin`, draws the line that the Wardrobe, Home and the player list
show, with the same `NameBadges` and `NamePlates` rules. It never gets a second version of the badges or plates.

| Condition | What shows |
|---|---|
| Distance, sneaking, invisibility, team rules | as the normal name tag |
| Behind blocks | a dim line; no solid plate shows through a wall |
| Your own player in first person | nothing |
| A plate that is off or unknown | the line without a plate, as before |
| `uiStyle` is `vanilla` | the normal name tag |
| `chatAnimations` is off | the plate, without movement |
| A player without Better-UI is looking | what that player saw before |

The plate takes the place of the dark background behind the name only; the rest of the line keeps it. Light level, the
score line below the name and nicknames from the server work as before. Plates need Better-Leveling 1.4.0 and Better-TabList
1.12.0 on the server, with `show_cosmetics` on.

## Movement

All menu movement is in `Motion`: the durations and curves are the constants at its top, and it keeps its own state,
because every server menu is a new screen. A page has no timers, curves or animation code of its own. With **Menu
animations** off, or in the `vanilla` style, everything is in place at once.

A page gets this from the parts it already uses:

| Part | Movement |
|---|---|
| `NativeMenuScreen`, `BetterUiScreen` | the window opens from 94 to 100 %, the content arrives again on a new page, coins and the floating amount are drawn above it |
| `Ui.button`, `ShopArt.button` | a soft light on hover and keyboard focus, down on a press, a dark lower edge on `PRIMARY` and `GOLD`, a shake after the server refuses |
| `Ui.card`, `Ui.itemButton` | a soft hover colour |
| `ShopArt.bar` | fills once when the page opens and moves to a new value |
| the balance in the top bar | counts to the new value, with "-45" or "+300" and coins from or to the last click |

A page adds the rest with these, using try-with-resources for the ones that return a `Scope`:

| Call | For |
|---|---|
| `Motion.card(g, box, index, hovered)` | around all drawing of one card: it arrives in turn (`index` is column plus row), rises on hover and sinks on a press |
| `Motion.enter(g, area, index)` | a panel or list that only arrives |
| `Motion.lively(g, x, y, Motion.hover(box, hovered))` | the item of a card grows and tilts |
| `Motion.section(key)` | a tab, filter or page number inside a page: call it every frame before drawing, and a change makes the content arrive again |
| `Motion.slide(group, line)` | where to draw the line below such a tab |
| `Motion.since(group, value)` with `pop` or `drop` | equipping something, or an item landing on the counter |
| `Motion.counted` | a price that counts up |
| `Motion.fill` | a bar that `ShopArt.bar` does not draw |
| `Motion.flash` with `sparks` | a challenge that is just finished |
| `Motion.bought()` | whether to show "Bought!" |

The rules:

- Only the drawing moves. Hit boxes stay at their final place and every click works from the first frame.
- Values change at once in the logic; only what is drawn follows.
- A server refresh of the same page does not restart the opening or move the player's place.
- Money is what the server says. A click never changes a balance, shows "Bought!" or sends coins flying.
- Movement follows the clock, not the frame count, and builds no textures per frame.
- The chest menus of players without Better-UI do not move.

## Places

| Place | What |
|---|---|
| Bottom left | the way back, then refresh and other small buttons |
| Bottom right, `away` | giving something up for good in a scene without pages or a main button, so nobody hits it while looking for the way back |
| Bottom right | the page number with its arrows, or the main button of a form |
| Top left | the title of a page below a tab |
| Top right of the page | a filter, or the one action for the whole page |
| Middle at the bottom | the two answers of a question, the main one first, with one line above them; or the one answer after a result. After a game the main one is always Back to lobby |

There is no Close button, the red cross at the top right does that.
