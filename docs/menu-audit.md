# Menu audit

Source audit of the in-game menus of six mods, dated 2026-12-23. Everything was read from source; nothing was built or run in game.

| Mod | Revision | Tree | Container GUIs | Section |
|---|---|---|---|---|
| SimpleEconomy | `14032d3` | clean | chest screens plus anvil prompts | 1 |
| Better-Leveling | `7e49f4d` | clean | 4 chest menus | 2 |
| Better-RTP | `832a9f1` | clean | 1 chest menu with 2 views, 1 anvil | 3 |
| Better-Limits | `c6b7f7a` | clean | 1 chest menu with 2 views | 4 |
| Better-Events | `97559c4` | clean | none | 5 |
| Better-Discord-Link | `d18df1b` | uncommitted changes | none | 6 |

Conventions:

- Slots are 0-based container slots: `row * 9 + column`. In a 6-row chest, 45-53 is the bottom row.
- L is left click, R is right click. Item names are vanilla item ids.
- Source paths are relative to the mod's repository or to the package named in its section. `:n` is a line number at the listed revision.
- For Better-Events and Better-Discord-Link, a search for menu, container and client screen classes in `src` had no hits. The same search does match Better-RTP and Better-Limits.

## GUI index

| Mod | Title | Rows | Opened by | Section |
|---|---|---|---|---|
| SimpleEconomy | Economy Menu | 3 | `/menu`, `/economy` | 1.3.1 |
| SimpleEconomy | Marketplace, or a shop's name | 6 | `/shops`, `/shop <player>` | 1.3.2 |
| SimpleEconomy | Shops | 6 | GUI only | 1.3.3 |
| SimpleEconomy | Categories | 3 | GUI only | 1.3.4 |
| SimpleEconomy | Listing | 4 | GUI only | 1.3.5 |
| SimpleEconomy | Confirm purchase, Confirm sale, Cancel buy order?, Feature listing?, Remove listing?, Buy a slot? | 3 | GUI only | 1.3.6 |
| SimpleEconomy | Buy orders | 6 | GUI only | 1.3.7 |
| SimpleEconomy | Sell to buy order | 3 | GUI only | 1.3.8 |
| SimpleEconomy | New buy order | 4 | GUI only | 1.3.9 |
| SimpleEconomy | My shop | 6 | `/shop` | 1.3.10 |
| SimpleEconomy | Sell an item | 4 | GUI only | 1.3.11 |
| SimpleEconomy | Manage listing | 4 | GUI only | 1.3.12 |
| SimpleEconomy | Admin shops, Admin shop | 6 | GUI only | 1.3.13 |
| SimpleEconomy | New admin listing, Edit admin listing | 5 | GUI only | 1.3.14 |
| SimpleEconomy | Inbox | 6 | `/inbox` | 1.3.15 |
| SimpleEconomy | Daily Rewards | 3-6 | `/daily` | 1.3.16 |
| SimpleEconomy | Coinflip Lobby | 6 | `/coinflip` | 1.3.17 |
| SimpleEconomy | New Coinflip | 3 | GUI only | 1.3.18 |
| SimpleEconomy | Accept Coinflip? | 3 | GUI only | 1.3.19 |
| SimpleEconomy | Coinflip | 3 | accepted challenge | 1.3.20 |
| SimpleEconomy | Anvil prompts (14 titles) | anvil | GUI only | 1.1 |
| Better-Leveling | Level | 3 | `/level` | 2.2 |
| Better-Leveling | Today | 5 | `/today` | 2.3 |
| Better-Leveling | Daily Challenges | 5 | `/dailies` | 2.4 |
| Better-Leveling | Wardrobe | 6 | `/wardrobe` | 2.5 |
| Better-RTP | RTP Hub (hub and list views) | 6 | `/rtp`, `/betterrtp` | 3.2, 3.3 |
| Better-RTP | Search destinations | anvil | GUI only | 3.4 |
| Better-Limits | Block limits (groups and blocks views) | 6 | `/limits` | 4.2, 4.3 |

## 1. SimpleEconomy

Paths are relative to `SimpleEconomy/src/main/java/com/simpleeconomy/`. "Filler" is GRAY_STAINED_GLASS_PANE with an empty name and hidden tooltip.

### 1.1 Shared behaviour

| Topic | Behaviour | Source |
|---|---|---|
| Container | `ServerMenu extends ChestMenu`, vanilla GENERIC_9x1..9x6; server-side only | `ui/ServerMenu.java` |
| Titles | Plain `Component.literal`, no translation keys | each screen's `title()` |
| Clicks | Only `ClickType.PICKUP`: button 0 = LEFT, button 1 = RIGHT. Shift, number keys, F, Q, double click and drag are ignored and resynced | `ui/ServerMenu.java:109-127,177-182` |
| Left vs right | Identical unless the handler checks `click.kind()`. Exceptions are listed in 1.2 | |
| Item movement | Impossible. Clicks on slots >= rows*9 go to `view.clickPlayerInventory`, used only by the draft screens | `ui/ServerMenu.java:109-127` |
| Navigation | Same rows + title: contents swapped in the same container. Otherwise a new container opens without a close packet (cursor position kept) | `ui/ServerMenu.java:43-59` |
| Button data | CUSTOM_NAME (non-italic) + LORE (gray by default). No custom marker or tag | `ui/Icons.java` |
| Pending | ShopView ignores clicks while an operation runs, redraws, then redraws again with the result | `ui/ShopView.java` |
| No runtime | BARRIER "Economy unavailable" at `rows*9/2` (3 rows: 13, 4: 18, 5: 22, 6: 27) on ShopView screens | `ui/ShopView.java:42` |
| Back / pager | ARROW "Back"; ARROW "Previous page"/"Next page", shown only when that page exists. No page number is shown anywhere | `ui/ShopView.java:92-96` |
| Server stop | Open ServerMenus are closed | `command/EconomyRuntime.java:105-115` |

#### Text input (anvil)
`ui/AnvilInputMenu.java:31-170`. Slot 0 = PAPER named with the current text. Slot 2 = PAPER (the text, lore "Click to confirm") or BARRIER with the error. Left or right click on slot 2 submits. Esc returns to the previous screen.

| Prompt type | Rule / error | Source |
|---|---|---|
| Text | "Use 1 to N characters" | `ui/ShopView.java:132` |
| Search | Any text; title "Search" | `ui/ShopView.java:141` |
| Number | Starts at "1"; "Enter a whole number from 1 to N" | `ui/ShopView.java:146` |
| Money | "Enter an amount above 0, at most X" | `ui/ShopView.java:153` |

All anvil titles: "Search", "Shop name", "Admin shop name", "Quantity", "Unit price", "New unit price", "Buy how many?", "Sell how many?", "Restock how many?", "Withdraw how many?", "Stock", "Buyback price", "Buyback budget", "Stake amount".

### 1.2 Controls where right click differs from left

| Screen | Slot | Left | Right |
|---|---|---|---|
| Marketplace | 38 Sort | next | previous |
| Marketplace | 39 Search | open anvil | clear search |
| Shops | 0-44 | open shop | toggle favorite |
| New/Edit admin listing | 21 Stock | anvil | unlimited |
| New/Edit admin listing | 23 Buyback price | anvil | off |
| New/Edit admin listing | 25 Buyback budget | anvil | unlimited |

### 1.3 Screens

#### 1.3.1 "Economy Menu": 3 rows, `ui/HubScreen.java`
Opened by `/menu`, `/economy`.

| Slot | Item | Name | Action | Permission |
|---|---|---|---|---|
| 4 | own PLAYER_HEAD | player name; lore "Balance: X" | none | |
| 10 | EMERALD | Market | Marketplace | shop |
| 11 | CHEST | My Shop | My shop | shop |
| 12 | ENDER_CHEST | Inbox | Inbox | use |
| 14 | CLOCK | Daily Reward | Daily Rewards | daily |
| 16 | SUNFLOWER | Coinflip | Coinflip Lobby | coinflip |
| 22 | BARRIER | Close | close | |

No permission: GRAY_DYE with the same name and "You don't have permission", no action (`:72`). No runtime: 13 BARRIER (`:47`). Rest is filler.

#### 1.3.2 "Marketplace", or the shop's own name: 6 rows, `ui/MarketScreen.java`
Opened by `/shops`, `/shop <player>`, Hub 10. **The title is dynamic in single-shop view** (`openShop`): it is the shop name.

- 0-35: listings, 36 per page (`:26,:78`). Lore: Price each, Stock (red at 0), optional "Buys at", "Shop: name (seller)", optional "Featured", "Click to view". Click: own listing goes to Manage listing, otherwise Listing.
- 13: BARRIER "No listings found" when empty (`:81`).

| Slot | Item | Name | Action | Line |
|---|---|---|---|---|
| 36 | PLAYER_HEAD | Browse shops | Shops | 88 |
| 37 | BOOKSHELF | Categories (lore "Current: ..") | Categories | 90 |
| 38 | HOPPER | Sort: X | L next / R previous | 97 |
| 39 | OAK_SIGN | Search | L anvil / R clear | 106 |
| 40 | APPLE / GOLDEN_APPLE | Favorites only: off/on | toggle | 122 |
| 41 | FIREWORK_STAR / NETHER_STAR | Featured only: off/on | toggle | 129 |
| 42 | WRITABLE_BOOK | Buy orders | Buy orders | 136 |
| 43 | COMMAND_BLOCK | Admin shops | Admin shops; only with admin.shop | 139 |
| 44 | IRON_INGOT / GOLD_INGOT | Add to / Remove from favorites | toggle; single-shop view only | 160 |
| 45 / 53 | ARROW | Previous / Next page | page | 84 |
| 46 | COMPASS "Main menu" / ARROW "Back" | | Hub / (single-shop view) Marketplace | 147 / 145 |
| 47 | ENDER_CHEST | Inbox | Inbox | 150 |
| 49 | SUNFLOWER | Balance: X | none | 152 |
| 51 | CHEST | My shop | My shop | 154 |

48, 50, 52 are filler. Any filter change resets to page 0. Sort order: NEWEST (default), PRICE_LOW, PRICE_HIGH, NAME, BEST_SELLING (`market/MarketSort.java`), shown through `ShopUi.pretty`.

#### 1.3.3 "Shops": 6 rows, `ui/MarketShopsScreen.java`
- 0-44: shops, 45 per page; favorites first, then admin shops, then by name. Owner head, or NETHER_STAR for admin shops; gold name = favorite. Lore: Owner, Listings, optional description, both click hints. **L opens, R toggles favorite** (`:55`).
- 22 BARRIER "No shops yet" (`:68`); 45/53 pager; 49 Back (`:70-71`).

#### 1.3.4 "Categories": 3 rows, `ui/MarketCategoryScreen.java`
0 NETHER_STAR "All categories" (`:35`); then (`:39`) 1 BRICKS Building, 2 OAK_SAPLING Nature, 3 REDSTONE Redstone, 4 IRON_PICKAXE Tools, 5 IRON_SWORD Combat, 6 BREAD Food, 7 BREWING_STAND Brewing, 8 ENCHANTED_BOOK Enchanting, 9 IRON_INGOT Ingredients, 10 CHEST Misc; 22 Back.
Also the category picker for the draft screens, with the same title. There, "All categories" keeps the current category.

#### 1.3.5 "Listing": 4 rows, `ui/MarketListingScreen.java`

| Slot | Content | Line |
|---|---|---|
| 4 | item (Price, Stock, Buys at, Shop, Sold) or BARRIER "No longer available" | 56-61 |
| 10 / 11 / 12 | EMERALD "Buy 1/16/64" (lore "Total: X") or GRAY_DYE "Not enough stock for N" | 96-100 |
| 13 | NAME_TAG "Buy custom amount" (stock > 0), anvil. **Own listing: ANVIL "Manage your listing"**, no buy/sell buttons | 105 / 65 |
| 19 / 20 / 21 | with buyback: GOLD_NUGGET "Sell 1/16/64" ("You get: X") or GRAY_DYE "Cannot sell .." | 127-132 |
| 22 | sell maximum | 127 |
| 23 | NAME_TAG "Sell custom amount" (max > 0), anvil | 120 |
| 27 | Back | 52 |
| 30 | CHEST "Visit <shop>", opens single-shop view | 62 |
| 31 | IRON_INGOT / GOLD_INGOT favorite toggle | 82 |
| 35 | COMMAND_BLOCK "Edit admin listing" (admin shop + admin.shop) | 71 |

Every buy/sell goes through "Confirm purchase" (`:171`) or "Confirm sale" (`:219`). If the terms changed, the confirm screen reopens with a red notice.

#### 1.3.6 Shared confirm screen: 3 rows, `ui/ShopConfirmScreen.java`
11 LIME_CONCRETE "Confirm" (pending: CLOCK "Processing..."); 13 subject icon; 15 RED_CONCRETE "Cancel", returns to the previous screen (`:46-53`).

| Title | Opened from |
|---|---|
| Confirm purchase | `MarketListingScreen.java:171` |
| Confirm sale | `MarketListingScreen.java:219`, `MarketFillScreen.java:86` |
| Cancel buy order? | `MarketOrdersScreen.java:89` |
| Feature listing? | `ShopListingScreen.java:187` |
| Remove listing? | `ShopListingScreen.java:209`, `ShopAdminListingScreen.java:174` |
| Buy a slot? | `ShopManageScreen.java:145` |

#### 1.3.7 "Buy orders": 6 rows, `ui/MarketOrdersScreen.java`
- 0-44: orders, 45 per page, newest first (`:51`). Lore: Pays each, "Wanted: n of total", Buyer, action. Own order: "Cancel buy order?". Other: "Sell to buy order".
- 22 BARRIER "No open buy orders" (`:60`); 45/53 pager (`:76`); 47 SPYGLASS "My orders only: on/off" (`:63`); 49 Back (`:62`); 51 WRITABLE_BOOK "New buy order" (`:71`) or BARRIER "Buy orders are disabled" (`:74`).

#### 1.3.8 "Sell to buy order": 3 rows, `ui/MarketFillScreen.java`
4 item (Pays, Wanted, You have, Buyer) or BARRIER "This order is no longer open" (`:50-56`); 10/11/12 GOLD_NUGGET "Sell 1/16/64", 13 sell maximum, each GRAY_DYE "Cannot sell .." when impossible (`:72-75`); 14 NAME_TAG "Sell custom amount", anvil (`:65`); 22 Back (`:47`). Leads to "Confirm sale".

#### 1.3.9 "New buy order": 4 rows, `ui/MarketOrderCreateScreen.java` (draft screen)

| Slot | Content | Line |
|---|---|---|
| 4 | chosen item, or LIGHT_GRAY_STAINED_GLASS_PANE "Choose an item" / "Click one in your inventory" | 39 |
| 10 / 11 / 12 | "Quantity 1/16/64": PAPER, LIME_DYE when selected | 40 |
| 13 | unused here (no "All" button) | 40 |
| 14 | NAME_TAG "Quantity: n", anvil "Quantity" | 40 |
| 20 | SUNFLOWER "Set unit price" / "Unit price: X", anvil | 41 |
| 24 | category icon "Category: X", opens Categories | 42 |
| 27 | Back | 43 |
| 31 | LIME_CONCRETE "Place buy order" (Nx name, "Held in escrow: X", "Balance: X") / GRAY_CONCRETE "Choose an item and price" / CLOCK "Processing..." | 46-50 |

Clicking a stack in the player's own inventory chooses the item. **Submits directly, no confirm screen.** Shared draft controls: `ui/ShopDraftScreen.java:53-106`.

#### 1.3.10 "My shop": 6 rows, `ui/ShopManageScreen.java`
Opened by `/shop`, Hub 11, Marketplace 51.

Without a shop: 22 EMERALD_BLOCK "Open your shop", anvil "Shop name" with default "<name>'s Shop" (`:63`); 51 Inbox; 52 Marketplace.

| Slot (with a shop) | Content | Line |
|---|---|---|
| 0-35 | own listings, 36 per page (Price, Stock, Sold, Featured), opens Manage listing. Free capacity: LIGHT_GRAY_STAINED_GLASS_PANE "Empty slot", opens Sell an item | 88-91 |
| 40 | OAK_SIGN shop name ("Slots used: a/b", "Balance: X"), no action | 97 |
| 45 / 53 | pager | 124 |
| 46 | EMERALD "Sell an item" or GRAY_DYE "All slots are in use" | 102-104 |
| 47 | NAME_TAG "Rename shop", anvil "Shop name" | 106 |
| 48 | CHEST "Buy an extra slot" ("Price: X"), opens "Buy a slot?"; or GRAY_DYE "Maximum slots reached" | 116-120 |
| 50 | SPYGLASS "View as customer", opens single-shop view | 122 |
| 51 | ENDER_CHEST "Inbox" | 46 |
| 52 | COMPASS "Marketplace" | 44 |

No direct button to the Hub.

#### 1.3.11 "Sell an item": 4 rows, `ui/ShopSellScreen.java` (draft screen)
Same layout as 1.3.9, with these differences: choosing an item sets the quantity to that stack's count; 13 = "All (n)"; quantities above the maximum are GRAY_DYE ".. unavailable" (`:45-49`). 31 LIME_CONCRETE "List for sale" (Nx name, each, Gross, Tax with %, Net payout) / GRAY_CONCRETE "Choose an item, quantity and price" / CLOCK (`:51-71`). **Lists directly, no confirm screen.**

#### 1.3.12 "Manage listing": 4 rows, `ui/ShopListingScreen.java`

| Slot | Content | Line |
|---|---|---|
| 4 | item (Price, Stock, Sold, "Featured until ..") or BARRIER "No longer available" | 53-57 |
| 10 / 11 / 12 / 13 | LIME_DYE "Restock 1/16/64", "Restock all (n)" | 95 |
| 14 | NAME_TAG "Restock custom amount", anvil | 85 |
| 16 | SUNFLOWER "Change price" ("Now: X"), anvil "New unit price" | 63 |
| 19 / 20 / 21 / 22 | ORANGE_DYE "Withdraw 1/16/64" ("Items go to /inbox"), "Withdraw all (n)" | 130 |
| 23 | NAME_TAG "Withdraw custom amount", anvil | 120 |
| 25 | FIREWORK_STAR "Feature listing" (Price, Lasts), opens "Feature listing?"; or NETHER_STAR "Already featured" | 173 / 168 |
| 27 | Back | 46 |
| 31 | CLOCK "Processing...", only while pending | 59 |
| 34 | TNT "Remove listing", opens "Remove listing?" | 72 |

Unavailable restock/withdraw: GRAY_DYE ".. unavailable" (`:98,:133`).

#### 1.3.13 "Admin shops" and "Admin shop": 6 rows, `ui/ShopAdminScreen.java` (admin.shop)
- **"Admin shops"**: 0-44 NETHER_STAR per shop ("Listings: n", "Click to manage"), opens "Admin shop" (`:71`); 49 Back (`:54`); 51 EMERALD_BLOCK "Create admin shop", anvil "Admin shop name" with default "Server Shop" (`:79`), CLOCK while pending; 45/53 pager.
- **"Admin shop"**: 0-44 listings, "Click to edit" (`:120`); 47 EMERALD "Add listing" (`:123`); 49 Back; 51 SPYGLASS "View as customer" (`:125`); 45/53 pager (`:127`).

#### 1.3.14 "New admin listing" / "Edit admin listing": 5 rows, `ui/ShopAdminListingScreen.java` (admin.shop, draft screen)

| Slot | Content | Line |
|---|---|---|
| 4 | item | 73 |
| 19 | SUNFLOWER unit price, anvil | 74 |
| 21 | BARREL "Stock: X": L anvil, R unlimited | 94 |
| 23 | GOLD_INGOT "Buyback price: X/Off": L anvil, R off | 113 |
| 25 | EMERALD "Buyback budget: X": L anvil, R unlimited; or GRAY_DYE "Set a buyback price to use a budget" | 135 / 131 |
| 31 | category | 78 |
| 36 | Back | 79 |
| 40 | LIME_CONCRETE "Save listing" / GRAY_CONCRETE "Choose an item and price" / CLOCK | 81-85 |
| 44 | TNT "Remove listing" (edit only), opens "Remove listing?" | 88 |

#### 1.3.15 "Inbox": 6 rows, `ui/InboxScreen.java`
Opened by `/inbox`, Hub 12, Marketplace 47, My shop 51.
- 0-44: entries, 45 per page (Quantity, From, Received, "Click to claim"); a click claims that entry (`:85`).
- 22 BARRIER "Your inbox is empty" (`:88`) or "Could not load your inbox" (`:75`); 45/53 pager (`:93`); 46 COMPASS "Marketplace" (`:67`); 49 HOPPER "Claim all" (`:90`), CLOCK "Working..." while pending (`:70`); 51 CLOCK "Refresh" (`:72`).
- No Back and no Hub button, also when it was opened from the Hub.
- Sources behind "From" (`inventory/InboxSource.java:3`): MARKET_PURCHASE, BUY_ORDER_FILL, LISTING_REMOVED, LISTING_WITHDRAW, HANDOFF_RETURN, LEGACY_IMPORT, ADMIN.

#### 1.3.16 "Daily Rewards": dynamic rows, `ui/DailyScreen.java`
Opened by `/daily`, Hub 14. `rows = min(6, ceil(cycle/7) + 2)`: 7-day cycle 3 rows (default), 14 days 4, 30 days 6.
- 0 ARROW "Back" to Hub (`:59`).
- 4 state: GOLD_BLOCK with glint "Claim day N", click claims (`:109`); LIME_DYE "Claimed today" (`:105`); CLOCK "Loading..."/"Claiming..." (`:82`); BARRIER "Could not load your streak", click retries (`:71`).
- 8 BOOK "Your streak": Current, Best, Grace days, Time zone (`:96`).
- Day i (0-based) at `9 + (i/7)*9 + 1 + i%7`, columns 1-7. A 7-day cycle uses 10-16. Stack count = day number.
- Day icon: claimed LIME_STAINED_GLASS_PANE; claimable CHEST with glint (click claims, `:142`); milestone DIAMOND; tomorrow CLOCK; otherwise PAPER. Lore: Reward, Milestone bonus, state.
- No pages; it shows the cycle containing the current day.

#### 1.3.17 "Coinflip Lobby": 6 rows, `ui/CoinflipLobbyScreen.java`
Opened by `/coinflip`, Hub 16.
- 0-44: creator heads, 45 per page; challenges aimed at you first, then your own, then others (`:138`). Lore: Stake, Creator picked, For, Expires in, action. Own: **cancels and refunds at once, no confirm**. Other: "Accept Coinflip?". Empty slots here are really empty, not filler.
- 22 PAPER "No open challenges" (`:83`); 45 ARROW "Back" to Hub (`:52`); 48/50 SPECTRAL_ARROW previous/next (`:88,:93`); 49 EMERALD "Create challenge" (`:100`) or BARRIER "Coinflip is disabled" (`:107`); 53 CLOCK "Refresh" (`:110`).
- **Slots differ from the market screens:** there 45/53 is the pager and 49 is Back.

#### 1.3.18 "New Coinflip": 3 rows, `ui/CoinflipCreateScreen.java`

| Slot | Content | Line |
|---|---|---|
| 4 | own head "Your balance" | 65 |
| 10 | GOLD_INGOT (Heads) / IRON_INGOT (Tails) "Side: X", toggle | 69 |
| 12-15 | presets min stake x1/x5/x25/x100: GOLD_NUGGET, selected GOLD_BLOCK; those above the max stake are omitted | 80 |
| 16 | NAME_TAG "Custom amount" (Min/Max), anvil "Stake amount" | 88 |
| 18 | ARROW "Back" to lobby | 51 |
| 22 | LIME_CONCRETE "Create challenge" (Stake, Side, Winner receives, Expires after) / CLOCK "Creating..." | 94-98 |

The GUI only creates open challenges. A challenge aimed at one player needs the command.

#### 1.3.19 "Accept Coinflip?": 3 rows, `ui/CoinflipConfirmScreen.java`
11 LIME_CONCRETE "Accept" (`:76`); 13 creator head with the terms (`:74`), or BARRIER "That challenge is no longer open" (`:60`), or CLOCK "Flipping..." (`:45`); 15 RED_CONCRETE "Back" to lobby (`:49`).

#### 1.3.20 "Coinflip" (animation): 3 rows, `ui/CoinflipAnimator.java`
11 creator head; 13 coin, GOLD_INGOT/IRON_INGOT; 15 acceptor head (`:173-181`). After the reveal: LIME_STAINED_GLASS_PANE "Winner" at 2+20 (creator won) or 6+24 (acceptor won), and 22 ARROW "Back to lobby" (`:186-190`). Default 60 ticks. Opened by the Settled event (`command/Notifications.java:34`), not by a command. The result is also posted in chat with [Rematch].

### 1.4 Commands and permissions

| Command | Opens / does | Permission |
|---|---|---|
| `/menu`, `/economy` | Economy Menu | use |
| `/shops` | Marketplace | shop |
| `/shop` | My shop | shop |
| `/shop <player>` | that player's shop; chat error "<name> has no shop." | shop |
| `/inbox` | Inbox | use |
| `/daily` | Daily Rewards | daily |
| `/coinflip` | Coinflip Lobby | coinflip |
| `/coinflip <amount> [heads\|tails] [player]` | creates a challenge, chat only; side optional (`DEFAULT_SIDE`), `/coinflip <amount> <player>` also works | coinflip |
| `/coinflip accept <id>`, `/coinflip cancel <id>` | id is a full UUID; a successful accept shows the animation | coinflip |
| `/bal [player]` | chat | use (+ balance.others) |
| `/pay <player> <amount>` | chat | pay |
| `/baltop` | chat, one configurable-size list, no pages | use |
| `/transactions [page]` | chat, page from 1, clickable "Next page", details on hover | use |
| `/eco add\|remove\|set <player> <amount>` | chat | admin |
| `/eco import-legacy [--dry-run]` | chat | admin.import |
| `/simpleeconomy reload` | chat | admin.reload |

Sources: `command/MenuCommands.java:22-49`, `command/CoinflipCommands.java:36-73`, `command/AccountCommands.java:33-68`, `command/AdminCommands.java:35-66`.

**Only reachable through a GUI (no command):** Shops, Categories, Buy orders, Admin shops, all listing/draft/confirm screens. **No command opens a menu at a given page, filter or listing.**

Permissions (`command/Permissions.java`): use, pay, balance.others, shop, coinflip and daily are for everyone; admin, admin.shop, admin.reload and admin.import need op level 2. NeoForge registers PermissionAPI nodes; Fabric only checks operator status.

### 1.5 Defaults that affect layout (`config/EconomyConfig.java:31-40`)
Tax 500 bps; 9 base slots, 18 max extra, 1000 per slot; featured 500 for 86400 s, max 7; max unit price 1,000,000; max stock 100,000; shop name max 32; buy orders on, max 5 open. Daily: UTC, 7-day cycle 100..400, milestones 7:500, 14:1500, 28:5000. Coinflip: min 10, max 100,000, fee 0, timeout 120 s, 3 open per player, 60 ticks. All of these are configurable.

### 1.6 Limitations

- Several titles are shared: "Categories", "Confirm sale" and "Remove listing?" are each opened from more than one place, and "Confirm sale" covers both buyback and buy-order fills.
- Shop names are free text with a length limit, so a single-shop view can carry the same title as another screen.
- Navigation slots are not uniform: slot 45 is "Previous page" in market screens and "Back" in the Coinflip Lobby. Slot 49 is Back, Balance, Claim all or Create challenge, depending on the screen.
- In-place updates keep the same container, so contents change without a new open event.
- "Place buy order", "List for sale" and cancelling your own coinflip run without a confirm screen.
- Page numbers are not shown.

## 2. Better-Leveling

Paths are relative to `Better-Leveling/src/main/java/com/betterleveling/`.

There are exactly four chest menus. A search for `openMenu`, `ChestMenu`, `MenuType.`, anvil, hopper, dialog and sign
UIs finds one `openMenu` call (`ui/Menus.java:25`) and these four classes.

| Screen | Title (plain literal) | Size | Command | Permission node (default) | Class |
|---|---|---|---|---|---|
| OVERVIEW | `Level` | 9x3 (27) | `/level` | `betterleveling:level` (everyone) | `ui/OverviewMenu.java` |
| TODAY | `Today` | 9x5 (45) | `/today` | `betterleveling:today` (everyone) | `ui/TodayMenu.java` |
| DAILIES | `Daily Challenges` | 9x5 (45) | `/dailies` | `betterleveling:dailies` (everyone) | `ui/DailiesMenu.java` |
| WARDROBE | `Wardrobe` | 9x6 (54) | `/wardrobe` | `betterleveling:wardrobe` (everyone) | `ui/WardrobeMenu.java` |

Titles: `ui/MenuScreen.java:4-7`. Commands: `command/BetterLevelingCommands.java:64-90`. Nodes: `command/Permissions.java:22-29`.
Titles are static: page, category and state never appear in them. No menu has filler panes or a close button.

### 2.1 Shared behaviour (`ui/ReadOnlyMenu.java`)

- **Clicks (`:123`)**: only `ClickType.PICKUP` with button 0 or 1 counts. Left and right click do the same thing in
  every menu. Shift-click, number keys, drop, middle click, drag and double-click collection do nothing.
  An offhand swap only resyncs the player inventory. Items cannot be moved (`quickMoveStack` returns EMPTY, `:143`).
- **Busy lock**: while an async action runs, all clicks are ignored.
- **Permission** is checked again on each button click. If it is gone, or the server context changed, the menu closes.
- **Refresh**: redraws every 20 ticks while open (`:31`, `:149`), so slot contents can change without a click.
- **Confirm gate (`:35`, `ui/ConfirmGate.java`)**: first click arms, second click confirms if it is 6 to 100 ticks later.
  Clicks sooner than 6 ticks are ignored and leave it armed. Changing the offer re-arms. Armed icons get a glint.
- **Navigation (`:81`)** opens the target menu in a queued task, and only if the player has that screen's permission.
- **Back (`:89`)**: `ARROW` "Back", always goes to OVERVIEW, even if the player came from TODAY. Hidden without the level permission.
- **Results** go to chat: green success text, or red text from `ui/ResultMessages.java`.
- **Opening (`ui/Menus.java:15`)** fails with a red chat line: "Better Leveling is unavailable" or
  "Your level data is still loading".
- Icons use CUSTOM_NAME plus LORE, non-italic, with extra tooltip details hidden (`ui/Icons.java`).

### 2.2 `Level` (OVERVIEW), 9x3

| Slot | Item | Name | Lore | Click | Shown when |
|---|---|---|---|---|---|
| 4 | PLAYER_HEAD (viewer) | `<star> <player>` | Level, Total XP | none | always |
| 11 | EXPERIENCE_BOTTLE | Progress | bar, XP to next level (or "Maximum level reached"), next star | none | always |
| 13 | CLOCK | XP today | Total / global cap, one line per capped source | none | today's XP is loaded |
| 15 | NETHER_STAR | `Next milestone: level N` or `All milestones reached` | coins, cosmetics, claim chunks, force-load chunks, homes | none | always |
| 20 | WRITABLE_BOOK | Daily Challenges | Click to open | open DAILIES | dailies permission |
| 22 | FILLED_MAP | Level perks | claim chunks, force-load chunks, homes | none | FTB Chunks or FTB Essentials homes active |
| 24 | ENDER_CHEST | Wardrobe | Click to open | open WARDROBE | wardrobe permission |

Capped sources: login, active time, quest, daily challenge, daily bonus, mining, combat, cobblemon.
There is **no button to TODAY**; it is only reachable with `/today`. No pages.

### 2.3 `Today` (TODAY), 9x5

| Slot | Item | Name | Lore | Click | Shown when |
|---|---|---|---|---|---|
| 0 | ARROW | Back | - | open OVERVIEW | level permission |
| 4 | CLOCK | Today | Day, "Resets in Xh Ym", red paused notice | none | always |
| 22 | CLOCK | Today is loading | - | none | XP totals not loaded; only 0 and 4 are drawn besides it |
| 10 | LIME_DYE claimed / GRAY_DYE not | Daily claim | claimed (+XP) or "Not claimed yet", login streak | **none** | loaded |
| 12 | EXPERIENCE_BOTTLE | Remaining daily XP | remaining, bar, used / cap | none | loaded |
| 14 | NETHER_STAR | Remaining XP | XP to next level, bar (or maximum level) | none | loaded |
| 16 | WRITABLE_BOOK | Daily challenges | completed, bonus claimed/open, free and paid rerolls left (or loading) | none | loaded |
| 18-26, centred | challenge icon | description | see below | open DAILIES | regular challenges; default 3 at 21, 22, 23 |
| 27-35, centred | challenge icon | `Bonus: ` + description | see below | open DAILIES | bonus challenges |
| 40 | WRITABLE_BOOK | Daily Challenges | Open to track or reroll | open DAILIES | dailies permission |

- Slot 10 is a status display. The menu has no claim action.
- Challenge lore: progress / required, bar, XP reward, coin reward (SimpleEconomy only), status, "Tracked",
  "Click to open daily challenges". Without the dailies permission the icons stay visible but do nothing.
- Tracking and rerolling are not possible here. No pages.
- "Paused" appears in any game mode other than survival or adventure (`bridge/ProgressGate.java`).

### 2.4 `Daily Challenges` (DAILIES), 9x5

| Slot | Item | Name | Click | Shown when |
|---|---|---|---|---|
| 0 | ARROW | Back | open OVERVIEW | level permission |
| 4 | CLOCK | Daily Challenges (day, reset timer, free and paid rerolls used, paused notice) | none | day loaded |
| 13 | CLOCK | Challenges are loading | none | day not loaded; replaces everything except Back |
| 9-17, centred | challenge icon | regular challenge | track / untrack | default 3 at 12, 13, 14 |
| 18-26 | ENDER_PEARL / GRAY_DYE | Reroll / No rerolls left | reroll / none | directly below its challenge; default 21, 22, 23 |
| 27-35, centred | challenge icon | `Bonus: ` challenge | track / untrack | bonus challenges |
| 36-44 | ENDER_PEARL / GRAY_DYE | Reroll / No rerolls left | reroll / none | directly below its bonus challenge |

**Challenge click (`DailiesMenu.java:108`)**
- Tracked: untrack. This includes completed and closed challenges.
- Not tracked and open: track (drives the boss bar).
- Not tracked and completed or closed: only redraws.
- Tracked or completed icons have a glint. If the boss bar toggle is off, open challenges show a red warning line.

**Reroll click (`:118`)**
- Two clicks through the confirm gate, then `rerollDaily`; chat says "Challenge rerolled". Progress on that challenge is lost.
- Free rerolls are used first, then paid ones. The limit is shared by all challenges. Defaults: 1 free, 1 paid, price 5,000 minor units.
- Cost line: "Cost: free (daily free reroll)", "Cost: free" (no SimpleEconomy or price 0), or "Cost: <coins>".
- No reroll icon when the challenge is completed or closed, or when the config allows 0 rerolls.
- "No rerolls left" is a static GRAY_DYE.

**Challenge icons, also used by TODAY (`:155`)**: LIME_DYE when completed, GRAY_DYE when closed, otherwise by type:
CRAFT_ITEM CRAFTING_TABLE, OBTAIN_ITEM CHEST, MINE_BLOCK STONE, KILL_MOB ZOMBIE_HEAD, ACTIVE_TIME COMPASS,
CATCH_POKEMON SNOWBALL, CATCH_TYPE SLIME_BALL, DEFEAT_WILD LEAD, DEFEAT_NPC EMERALD, EVOLVE_POKEMON AMETHYST_SHARD,
HATCH_EGG EGG, COMPLETE_QUEST BOOK.

"Closed" means another bonus was completed first; only the first completed bonus pays. No pages.

#### Centred row layout (`ui/MenuLayout.java:11`), columns 0-8

| Count | Columns | Count | Columns |
|---|---|---|---|
| 1 | 4 | 6 | 1,2,3,5,6,7 |
| 2 | 3,5 | 7 | 1-7 |
| 3 | 3,4,5 | 8 | 0-7 |
| 4 | 2,3,5,6 | 9 | 0-8 |
| 5 | 2-6 | | |

Regular count is `picksPerDay`, 1 to 9, default 3 (`core/config/DailyConfig.java`). A generated day has 1 to 3 bonus choices
(`daily/ConfiguredDailyPlanner.java:55-73`): slot 31, slots 30 and 32, or slots 30, 31, 32. Rerolls are at +9.
At most 9 per row are drawn; extra entries would be dropped silently.

### 2.5 `Wardrobe` (WARDROBE), 9x6

| Slot | Item | Name | Click |
|---|---|---|---|
| 0 | NAME_TAG | Title (default tab) | show category, page 1 |
| 1 | PAPER | Badge | same |
| 2 | MAGENTA_DYE | Name gradient | same |
| 3 | BLAZE_POWDER | Trail | same |
| 4 | OAK_DOOR | Join message | same |
| 5 | DARK_OAK_DOOR | Leave message | same |
| 6 | SKELETON_SKULL | Death message | same |
| 7 | FIREWORK_ROCKET | Level up effect | same |
| 8 | empty | | |
| 9-44 | category item, or GRAY_DYE if unavailable | cosmetic name | depends on state, see below |
| 45 | SPECTRAL_ARROW | Previous page ("Page n / m") | previous page; only when there is one |
| 46 | ARROW | Back | open OVERVIEW; level permission |
| 47 | empty | | |
| 48 | LIME_DYE on / GRAY_DYE off | Other players' trails: on/off | toggle |
| 49 | same | Level up effects: on/off | toggle |
| 50 | same | XP action bar: on/off | toggle |
| 51 | same | Challenge boss bar: on/off | toggle |
| 52 | empty | | |
| 53 | SPECTRAL_ARROW | Next page ("Page n / m") | next page; only when there is one |

The selected tab has a glint and a yellow name.

**Cosmetic click by state (`WardrobeMenu.java:78`)**

| State | Icon | Last lore line | Click |
|---|---|---|---|
| EQUIPPED | category item, glint | Equipped - click to unequip | unequip, one click |
| OWNED | category item | Owned - click to equip | equip, one click; one per category |
| PURCHASABLE | category item, grey name | price, Click to buy / Click again to confirm | buy, two clicks |
| LEVEL_LOCKED | GRAY_DYE | price, Requires level N | none |
| ECONOMY_UNAVAILABLE | GRAY_DYE | price, The economy is unavailable | none |
| NOT_FOR_SALE | GRAY_DYE | Unlocked by reaching level N, or Not for sale | none |

- Buying does not equip the cosmetic; that takes another click.
- Lore starts with a preview: styled text for titles, badges, gradients and messages; particle id for trails; sound and firework colours for effects.
- Chat results: "Equipped X", "Unequipped X", "Purchased X", "<toggle> enabled/disabled".

**Pages**: 36 per page, per category. Category and page live in the open menu only, so reopening starts at Title, page 1.
The default catalog (`core/config/DefaultContent.java:122`) has 9 titles, 5 badges, 6 gradients, 6 trails, 2 join, 1 leave, 1 death and
3 effects, so no arrows appear unless the server config adds more than 36 to one category.

### 2.6 Navigation

```
/level    -> Level            -> [20] Daily Challenges, [24] Wardrobe
/today    -> Today            -> [0] Level, [40 and challenge icons] Daily Challenges
/dailies  -> Daily Challenges -> [0] Level
/wardrobe -> Wardrobe         -> [46] Level
```

### 2.7 Commands without a menu

- `/level perks audit [player]`, `/level perks reconcile [player]`: `perks.self` (everyone), `perks.others` (operators).
- `/leveladmin addxp <player> <amount>`, `setlevel <player> <level>`, `grantcosmetic <player> <cosmeticId>`, `resetdailies <player>`: `admin` (operators).
- `/betterleveling reload`: `reload` (operators).

On NeoForge the nodes go through PermissionAPI. On Fabric they are hardcoded to everyone or operators.
Quirk: `/level` also accepts players who only have a perks node, but opening the menu still needs `level`
(otherwise "You do not have permission").

### 2.8 Limitations

- `Level` has no button to `Today`, and Back always returns to `Level`.
- `Today` cannot claim, track or reroll.
- Challenge and reroll slots in `Daily Challenges` move with the number of challenges, and reroll icons disappear per challenge.
- No command opens a wardrobe category or page, or a specific challenge.
- `LevelingService.purchaseBonusChallenge` exists, but no menu or command calls it.

## 3. Better-RTP

Sources: `Better-RTP/src/main/java/com/betterrtp/ui/{HubMenu,SearchMenu,Menus,Stacks,Pages,Listing,Durations}.java`, `core/ClickGuard.java`, `mc/{Controller,Catalog}.java`, `command/RtpCommands.java`.

### 3.1 Entry points and commands (`RtpCommands.java:33-58`)

| Command | Permission | Effect |
|---|---|---|
| `/rtp`, `/betterrtp` | all players | opens the hub |
| `... cancel` | all | cancels the active teleport, else "You have no teleport in progress." |
| `... random` | all | starts a random teleport, no GUI |
| `... biome <id>` | all | biome teleport; id must exist in the player's dimension |
| `... structure <id>` | all | same for structures |
| `/betterrtp reload` | level 2 | reloads the config |

`/rtp` is only registered if it is free or `overrideRtp` is on. `/betterrtp` is always registered. No command opens a list, a page, a mod filter or the search directly.

### 3.2 "RTP Hub", hub view (9x6, `HubMenu.java:94-111`)

Title `RTP Hub` (`Menus.java:29`). Filler: cyan pane on 0-8 and 45-53, gray pane on 9-44, tooltips hidden.

| Slot | Item | Name | Lore | Click |
|---|---|---|---|---|
| 4 | clock | Your status | `Balance: x` (economy linked only; "loading" / "unavailable" possible), `Level: n` (if > 0), `Ready in 1h 2m 3s` (red) or `Ready to teleport` (green) | none |
| 20 | ender pearl (Random's icon) | Random teleport | `Price: x` or `free`; `Cooldown: x` or `none`, plus `(level n, normally y)` when reduced; `Click to teleport` | start random teleport |
| 20 (blacklisted) | barrier | Random teleport disabled | - | none |
| 22 | grass block | Biomes | Pick the biome you land in | list view, biomes |
| 24 | chiseled stone bricks | Structures | Teleport near a structure | list view, structures |
| 40 | spyglass | Search | Find a biome or structure by name | opens the search anvil, empty query |
| 49 | barrier | Close | - | closes |

Redraws every 20 ticks, so the cooldown counts down live (`HubMenu.java:316-321`). The balance is requested once, when the menu opens.

### 3.3 "RTP Hub", list view (`HubMenu.java:113-157`)

Same container and title, redrawn in place. After a search it is a new container with the same title. Filler: gray 0-44, cyan 45-53.

| Slot | Item | Name | Lore | Click |
|---|---|---|---|---|
| 0-44 | destination icon (fallback filled map) | destination name; structure gold, biome green | `Structure from <mod>` or `Biome from <mod>`, price, cooldown, `Click to teleport` | start that teleport |
| 22 (empty list) | barrier | Nothing to show | - | none |
| 45 | oak door | Back | - | hub view, also from search results |
| 46 | spyglass | Search | as hub | search anvil, prefilled with the current query |
| 48 (page > 1) | arrow | Previous page | - | page -1 |
| 49 | paper | Page x of y | `n destinations`, `Search: <query>` if any, `Balance: x` if any | none |
| 50 (not last) | arrow | Next page | - | page +1 |
| 52 (more than one mod) | bookshelf | `Mod: All` or `Mod: <name>` | Left click: next mod / Right click: previous mod | **left +1, right -1**; wraps, "All" is part of the cycle; resets to page 1 |
| 53 | barrier | Close | - | closes |

- 45 entries per page. Order: `minecraft` namespace first, then namespace, then name.
- Blacklisted destinations are hidden. Entries come from the player's current dimension (`Catalog.java:39`).
- The list does not refresh by itself.
- Slot 52 is the only button in this mod where left and right click differ.

### 3.4 "Search destinations" (anvil, `SearchMenu.java`)

Title `Search destinations` (`Menus.java:34`). Searches biomes and structures together.

| Slot | Item | Name | Lore | Click |
|---|---|---|---|---|
| 0 input | name tag | current query | Type a name above | none (resent) |
| 1 | empty | | | none |
| 2 result | paper | `1 match` / `n matches` | Click to view | opens "RTP Hub" list view with the results |
| 2 (no match) | barrier | No matches | - | villager "no" sound, stays open |

- The count updates while typing. Every whitespace-separated word must occur in "name + id", ignoring case.
- An empty query matches everything, so clicking the result then lists all destinations.
- XP cost is forced to 0. There is no Back or Close button; Esc closes.

### 3.5 What a teleport click does (`HubMenu.java:262-276`, `Controller.java:115-197`)

1. Blacklisted by now: "no" sound and redraw.
2. Preflight: request already active, cooldown, then balance when price > 0. Refusal: red chat message, "no" sound, menu stays open.
3. Accepted: menu closes, warmup starts with a chat line that has a clickable `[Cancel]` (`/betterrtp cancel`) and an action bar countdown.
4. Moving more than 0.5 blocks, damage, death or a dimension change cancels. Level 2 operators skip the warmup.

There is no confirmation step, also not for paid teleports.

### 3.6 Behaviour shared by the Better-RTP and Better-Limits menus

- Only a normal left or right click runs a button. Shift, number key, drop, double click, drag and offhand swap do nothing.
- Left and right do the same everywhere except the RTP mod filter (slot 52).
- `ClickGuard`: 4 tick delay after opening and between clicks. It is sealed once a leave action starts.
- Closing or switching containers happens in a later server task, not inside the click packet.
- Menus become invalid on death, disconnect or dimension change.
- Sounds: button click for navigation, page turn for paging, villager "no" for refusals, pitch 1.2 for the mod filter and the team toggle.
- Difference: Limits swaps its 54 slots for display-only `ButtonSlot`s against inventory sorting mods (`ButtonSlot.java:10`). RTP has no equivalent and relies on `clicked`, `quickMoveStack` and the drag overrides. Whether a sorting mod can move RTP's icons was not tested.

### 3.7 Limitations

- No command opens a list, page, mod filter or search directly.
- Both hub views and search results share the title `RTP Hub`.
- Paid teleports have no confirmation step.
- Lists only contain destinations of the player's current dimension, and do not refresh by themselves.

## 4. Better-Limits

Sources: `Better-Limits/src/main/java/com/betterlimits/ui/{LimitsMenu,Menus,Entries,Pages,Stacks,ButtonSlot,ClickGuard}.java`, `mc/Controller.java`, `core/{LimitEngine,Usage}.java`, `command/{LimitsCommands,Permissions}.java`.

### 4.1 Entry points and commands (`LimitsCommands.java:33-50`)

| Command | Permission | Effect |
|---|---|---|
| `/limits` | all players | verifies the whole team's records, then opens the menu |
| `/limits admin reload` | `betterlimits.admin` (default level 2) | reloads the config |
| `/limits admin inspect <player>` | same | chat text: usage per group, max 20 positions each |
| `/limits admin clean` | same | verifies all records on the server |

The admin commands have no GUI. No command opens a specific group or page.

### 4.2 "Block limits", groups view (9x6, `LimitsMenu.java:72-83`)

Title `Block limits` (`Menus.java:23`). Filler: gray 0-44, cyan 45-53.

| Slot | Item | Name | Lore | Click |
|---|---|---|---|---|
| 0-44 | first valid block of the group (fallback barrier) | group name | `You: n/cap`, `Team: n/cap` (only `n` when unlimited), `Click to see the blocks` | blocks view of that group |
| 22 (no groups) | barrier | No blocks are limited | - | none |
| 48 (page > 1) | arrow | Previous page | - | page -1 |
| 49 | paper | Block limits | `Page x of y`, `n limits` | none |
| 50 (not last) | arrow | Next page | - | page +1 |
| 53 | barrier | Close | - | closes |

- Both usage lines share one color, from the worse of the two caps: green, yellow from 75%, red at the cap (`Usage.java:8-28`).
- Groups are in config order. The view redraws every 20 ticks.

### 4.3 "Block limits", blocks view (`LimitsMenu.java:85-114`)

Same container and title; the group name is only shown on slot 49.

| Slot | Item | Name | Lore | Click |
|---|---|---|---|---|
| 0-44 | the group's icon | owner's name | dimension id, `x / y / z`, `n blocks away` or `other dimension`, `[Highlight]` | highlight (4.4) |
| 22 (empty) | barrier | No blocks placed | - | none |
| 45 | oak door | Back | - | groups view, page 1 |
| 46 | player head (Mine) / white banner (Team) | `Showing: Mine` / `Showing: Team` | Click to show the whole team / only yours | toggles scope, resets to page 1 |
| 48 / 50 | arrow | Previous page / Next page | - | page -1 / +1 |
| 49 | paper | group name | `Page x of y`, `n blocks` | none |
| 52 | brush | Verify / Clean | Removes records of blocks that are gone; Unloaded chunks are skipped. After a click the first line becomes `Removed n records` | removes stale records in the current scope (all pages), redraws |
| 53 | barrier | Close | - | closes |

- Opens on "Mine". Nearest first, other dimensions last.
- Not refreshed by itself, on purpose: entries would move under the cursor (`LimitsMenu.java:231`).
- If the group disappears from the config, the next redraw falls back to the groups view.

### 4.4 Highlight (`LimitsMenu.java:190-200`, `Controller.java:91-100`)

- Record gone or owner no longer on the team: "no" sound and redraw, menu stays open.
- Otherwise the menu closes first, then one of: chat "That block is in <dim> at x y z.", chat "too far away to highlight" (beyond 256 blocks), or a 20 second in-world highlight.

### 4.5 Limitations

Click handling, delays and sounds are described in 3.6.

- Both views share the title `Block limits`; the group name is only shown on slot 49.
- No command opens a group or page, or highlights a block. `/limits` always verifies the team's records before it opens the menu.
- The blocks view does not refresh by itself.
- Highlighting is refused beyond 256 blocks and in other dimensions.

## 5. Better-Events: no container GUI

Player-facing surfaces are commands, chat, boss bar, titles and action bar.

| Command (`EventCommands.java:38-71`) | Permission | Effect |
|---|---|---|
| `/event`, `/event status` | all | chat: running event, time left, task, community goal, top 5 and own rank; or next start and last event |
| `/event submit` | all, player only | submits items for the running event |
| `/event hide`, `/event show` | all, player only | hides or shows the event display for that player |
| `/event start <type>` | level 2 | starts an event |
| `/event stop` | level 2 | stops it and pays the rewards |
| `/event reload` | level 2 | reloads the config |

- Types for every profile: scavenger_hunt, fishing_derby, trivia, word_scramble. Only `atm10`: variety_mob_bounty, precision_craft. Only `allthemons`: type_catch_contest, battle_blitz, apricorn_harvest.
- Boss bar text: `<Event> | m:ss | #rank or Unranked | n points`. Green, yellow at 25% time left, red in the last 10 seconds (`Presentation.java`).
- Trivia and word scramble are answered in normal chat; a correct answer is hidden from chat.
- Limitation: there are no menu slots, items or pages; the controls are the commands above, plus chat answers for trivia and word scramble.

## 6. Better-Discord-Link: no container GUI

Audited from the working tree, which contained uncommitted changes.

| Command (`minecraft/Commands.java:22-41`) | Permission | Effect |
|---|---|---|
| `/global`, `/global toggle` | all, player only | toggles global chat for the player |
| `/g <message>` | all, player only | sends one global message |
| `/discord` | all | clickable invite link in chat |
| `/verify`, `/verify info` | all, player only | link status and instructions |
| `/bdl status`, `/bdl reload` | level 2 | bridge status / reload |
| `/bdl maintenance on`, `off`, `status` | level 2 | maintenance mode |

Discord side (`transport/discord/DiscordTransport.java:376-406, 478-657`), not Minecraft GUIs:
- Slash commands: `/verify <code>`, `/unlink [confirm]`, `/list`, `/online`, and for staff `/staff-verify <minecraft> <user>`, `/staff-unverify [minecraft] [user]`.
- `/unlink` without `confirm` shows two buttons: `Confirm unlink` and `Cancel`.

Limitation: there are no menu slots, items or pages in Minecraft; every in-game action is a command.
