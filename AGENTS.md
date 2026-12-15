# Maintaining TownTrade

TownTrade targets Minecraft Java 26.1.2, Fabric, and JDK 25. The mod ID and command namespace are `towntrade`. This guide is for maintainers and automated contributors adapting TownTrade to a server or modpack. The default prices, item mix, and integrations came from Filmorae’s server. Use runtime configuration when it covers the requested change.

## Project map

| Area | Entry points |
| --- | --- |
| Boot, commands, and event registration | `src/main/java/dev/geduu/towntrade/TownTrade.java` |
| Server-side quotes, transactions, sessions, and timers | `TradeService`, `TradeRules`, `InventoryPlan` |
| SQLite, recovery, and world migrations | `TradeStore`, `PlayerTransactionTag`, the mixins in `src/main/java/dev/geduu/towntrade/mixin/` |
| Server configuration and catalogue migrations | `TradeConfig`, `ServiceConfig`, `CatalogRetailUpgrade`, `CatalogMineralsUpgrade`, `ShelfCatalog`, `src/main/resources/towntrade-economy.json`, `src/main/resources/towntrade-shelf.json` |
| Optional item and season support | `TradeItems`, `SeasonPrices` |
| Flight and enchanting | `FlightPermits`, `EnchantDesk`, `EnchantPricing` |
| Client/server protocol | `TradeWire` in the main source set, `TradeClient` in the client source set |
| Client UI | `src/client/java/dev/geduu/towntrade/`, including `TradeScreen`, `BalanceScreen`, `PermitScreen`, and `EnchantScreen` |
| Civic board | `TradeBoard`, `BoardPanel`, `TradeBoardEntity`, `BoardSnapshot`, and `TradeBoardRenderer` |
| Client search and presentation | `OfferSearch`, `NumberScroll`, `CurrencyDisplay`, and `src/main/resources/assets/towntrade/lang/` |
| Tests | `src/test/java/dev/geduu/towntrade/EconomyRulesTest.java` |

Fabric Loom separates common and client sources. Keep client-only Minecraft classes in `src/client/java` so dedicated servers can load the common classes. The package name is `dev.geduu.towntrade`. Public in-game credits and the icon are in `src/main/resources/fabric.mod.json` and `src/main/resources/assets/towntrade/icon.png`.

## Adapting the economy

| Goal | Start here |
| --- | --- |
| Change a live server’s economy | Edit `config/towntrade/economy.json` in that server’s instance and restart. Change the bundled `towntrade-economy.json` to ship new defaults for fresh installs. |
| Add or remove products | Use unique, stable product IDs and fully qualified item IDs. Use `potion` when the catalogue row represents a particular potion variant. Absent mod items are skipped when the server resolves the catalogue. |
| Change buy, sell, or restock rules | `buyPrice` and `sellPrice` are copper per transaction batch. `buyBatch` and `sellBatch` count items. `capacity` and `restock` also count items. Set `capacity` to zero on a positively priced retail entry to make it order-only. `minutes` sets restock or order-arrival time and currently validates from 10 to 20. |
| Change quota or order settings | The economy configuration controls pool capacity and points per minute, per-batch quota cost, order limits, protection minutes, premiums, and the expiry time zone. The existing pool keys are `building`, `crops`, and `minerals`. |
| Replace Coins with another item mod | Change the three `coins[].item` identifiers on the server. The current denomination order and values are fixed to 1, 16, and 256. Updating the exchange system means updating validation, server bank handling, currency labels, `TradeScreen` quotes, and `BalanceScreen` decomposition together. Plan a balance migration if the base unit’s value changes. |
| Add a category or shop pool | Look at the fixed SuperBuy tab order in `TradeScreen`, the `TradeRules.Pool` enum, command registration in `TownTrade`, default config, and language files. |
| Adjust optional integrations | The bundled crop list is an explicit catalogue. `SeasonPrices` reads the overworld season reflectively when Serene Seasons is present. Missing or incompatible season APIs fall back to base prices. Easy NPC dialogue actions call commands and require the same permissions as other counter entry points. |
| Adjust flight or enchanting | Edit `config/towntrade/services.json` for flight price/ranges, enchantment weights, and curse policy. `ServiceConfig` creates that file on first run. Change `FlightPermits` or `EnchantPricing` for game-rule changes. |

`TradeConfig` checks the highest seasonal buyback rate against the lowest comparable retail rate by cross-multiplying batch sizes. Keep that invariant when changing default prices. Stock linkage keys on the actual item and potion variant, while persisted stock and order references use the product ID. Retain existing IDs or migrate their references when changing the catalogue. The `retailCatalogVersion` field records whether the one-time additions to legacy catalogue configurations have been applied. The `mineralsCatalogVersion` field tracks the separate one-time update of unchanged mineral defaults. The ingot gets its own product ID. Orders for a discontinued product are unavailable and do not count toward active order limits. `towntrade-shelf.json` is the source for the expanded vanilla shelf. `ShelfCatalog` uses `shelfCatalogVersion` to add these rows once and skips any conflicting product ID, existing item, or currency. Changing a bundled price alone only affects newly generated configs.

## Server authority and persistence

- The server computes quotes, checks balances, stock, quotas, order ownership, and actual inventory contents before a transaction. The client’s quantity limits are previews. Purchase orders lock the total price and item quantity at placement. Legacy records without a quantity deliver one configured batch. The entire order is picked up in one transaction. The protocol pairs each request with the current view’s token and a monotonically increasing sequence number. Keep the `open` command guarded by the Gamemasters permission. `info` and `active` operate on the invoking player.
- `TradeWire` uses versioned Fabric payload IDs and JSON records for offers, board state, and actions. Coordinate both source sets when changing packet fields. Change payload IDs for incompatible clients and verify handling of missing or mismatched client versions. Keep client actions localised via `towntrade.*` keys and update all five translations with matching placeholders. Vanilla and modded item names come from the client’s resource packs.
- The server thread owns live world and inventory state. The single SQLite writer owns durable work. Inventory-changing deals prepare a journal entry, recheck and apply an `InventoryPlan` on the server thread, save a player NBT transaction marker, then commit the ledger change and receipt. Recovery uses the saved player marker to distinguish applied and unapplied transactions. Preserve idempotence and the order of these steps. Back up the world ledger and player data together before changing the schema.
- Timed state derives from epoch milliseconds. Stock and quota catch up after a pause, and order expiry uses the configured civil time zone. The first landing after an airborne permit revocation is protected once. The player data mixins clear temporary vanilla flight abilities on disk and retain the information needed to handle reconnects. Keep creative and spectator abilities distinct from TownTrade’s temporary abilities.
- Flight purchases add to unused credit and do not change the existing expiry until activation. Activation consumes the total unused credit and extends a running permit or starts one at the current time. The SQLite migration converts legacy permit window arrays into credit records. An already started window keeps its expiry and future windows become unused credit.

## Installed service accounts

Call `TownTrade.accounts(server)` on the server thread to get the current world's `AccountService`. Use
`balance` for a preview and `exchange` to debit copper and apply exact validated main-inventory slot changes
together. A zero-copper exchange delivers items with the same recovery guarantees. The calling mod must
durably save each operation UUID before an exchange and reconcile ambiguous responses with `result`.
Service receipts survive normal history pruning. Keep this interface server-only and derive prices and
inventory changes from trusted server state.

## Builder / SuperBuild integration

The `1.1.2+sb.alpha.1.mc26.1.2` build adds the trusted server-side methods `AccountService.buildQuote` and `buildExchange`. Builder owns the NPC and player commands, placement checks, approvals and construction. TownTrade provides retail stock, balances, validated inventory changes and durable receipts.

- `buildQuote` returns a copper price for eligible stocked items, or `-1` when the selection cannot be supplied. It does not reserve stock. `buildExchange` recalculates price and stock at settlement. Quantities must match whole sale batches for purchases. Order-only listings and out-of-stock products are ineligible. Builder applies its own per-project limits before calling this API.
- A positive net amount debits the account. A negative net amount credits a trusted refund. Derive the net amount, retail price, inventory slot changes and refund quantities from server state. Treat the API as callable only by trusted installed mods. Never pass client-supplied amounts to it.
- `TradeStore.Change.supplies` contains product IDs and the resulting stock states. Apply those changes in the same SQLite transaction as the balance, inventory journal and service receipt. Refresh stock views after commit. Refund stock is capped by current product capacity. Preserve existing receipt action keys when migrating saved data.
- Persist the caller's operation UUID and proposed state before initiating the exchange. If the response is uncertain, reconcile with `result` before retrying or refunding. Current stock can change between attempts. Keep the service receipt and the caller's pending state in the same backup.
- Exercise insufficient stock, changed prices, batch boundaries, competing purchases, and cancellation with unused supplies alongside the ordinary economy tests. Verify an ambiguous result after restarting both mods in an isolated world.

## Civic Trading Board

- `TradeBoard` validates a same-facing panel rectangle at assembly and installs one controller at its lower-left corner. Other panels are ordinary blocks. Check controller bounds and load state before reading across a chunk boundary.
- The controller refreshes at most once per second when a nearby player tracks it. `TradeService.publicBoard` caches one projection for all boards and invalidates it on committed stock or order changes and scheduled transitions. The public snapshot includes requester display names and scheduled times. Keep player UUIDs, balances, inventories, and quotas private.
- `TradeBoardEntity` persists the display data and sends updates through vanilla block-entity sync. Keep older `BoardSnapshot` data decodable for existing worlds and Flashback recordings. The renderer handles page rotation and countdowns on the client. Flashback renders the recorded snapshot with scheduled times.
- `board_pixels.png` is the screen texture and `board_pixels_s.png` supplies LabPBR emission. Keep the screen geometry's UVs nondegenerate and test text contrast with and without shaders.

## Build and verify

- Run `./gradlew build` with JDK 25. The Java `economyRulesTest` task is attached to `test` and can also be run directly. It covers pricing, timers, permits, journal recovery, and order deletion. Fabric Loom packages the client classes and the SQLite JDBC dependency in the mod JAR. Preserve the executable bit on `gradlew`.
- Use a clean temporary world for manual checks. Start a dedicated server with Fabric API and the same TownTrade JAR as the client. Install Coins 3.0.0 or configure equivalent registered items. Check the player commands, administrator-targeted counters, deposit/withdrawal, purchase and buyback, and the affected UI and language. Add optional mods when testing their integration.
- For economy or data changes, exercise simultaneous operations, rejected deals, restart persistence, and migration from a representative older save. For flight changes, check activation, extension, reconnect, midair expiry, and a normal second fall. For mods or item catalogue changes, test both with and without the optional dependency.
- For board changes, assemble a 9×6 board across a chunk border, test several pages of active orders, and verify a completed order leaves the display while its history remains. Check Flashback recording, seeking, and export against a world with a populated board.
