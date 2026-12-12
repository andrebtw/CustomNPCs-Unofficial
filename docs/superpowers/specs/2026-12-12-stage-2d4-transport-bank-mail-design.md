# Stage 2d-4: Transport, Bank and Mail — Design

Date: 2026-12-12. Written from the porting plan (`docs/PORTING_PLAN.md`, "Next slices": **2d-4** transport, bank and
mail: the controllers and their saved state, import of the matching 1.12.2 `customnpcs/` data, and any `/noppes`
subcommands 1.12.2 had for them) and the 1.12.2 sources. The user asked for the design without a question round, so
every choice below that the porting plan or the user does not state is **the writer's call**, marked *(call)*, and
open to the user's review.

1.12.2 sources (read-only): `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`
- `controllers/TransportController.java`, `controllers/data/{TransportCategory,TransportLocation,PlayerTransportData}.java`,
  `roles/RoleTransporter.java` (unlock and travel rules), `packets/server/SPacketDimensionTeleport.java`
- `controllers/BankController.java`, `controllers/data/{Bank,BankData,PlayerBankData}.java`,
  `packets/server/SPacketBank{Buy,Regrade,Lock,ClearCeil,ResetCeil}.java` (cell rules)
- `controllers/data/{PlayerMail,PlayerMailData}.java`, `packets/server/SPacketPlayerMail{Read,TakeMoney,Ransom,Return,
  Delete,Send}.java`, `ServerTickHandler.java` (mail arrival and expiry, every 200 ticks)
- `controllers/data/PlayerGameData.java` (`GameData.Money`/`Donat`), `command/CmdMoney.java` (`/moneynpc`)
- `controllers/PlayerDataController.java`, `controllers/data/PlayerData.java` (the `playerdata/` folder)
- `packets/server/SPacketQuestCompletionCheck.java` (money and mail rewards), `NoppesUtilServer.java` (dialog mail)
- `CustomNpcs.java` (mail timings, coin commission, currency symbols)

## Intent

A server admin who ran CustomNPCs on 1.12.2 copies the old world's `customnpcs/` folder into a 1.21.11 world. The
transport categories and locations, the bank definitions, the public bank contents, and each returning player's
money, unlocked transport locations, private bank contents and mailbox load, with their items upgraded. The rules
behind them run on the server: a player pays to travel to a location they unlocked, opens and upgrades bank cells,
receives mail after a delivery delay, reads it (starting its quest), takes its money, pays its ransom or returns it.
Quests now pay their money and send their mail. The screens (transporter, bank, mailbox), the NPC roles that open
them (transporter, banker, postman), the mailbox block and every packet come with stages 3 and 4; this slice is
their server half.

## What can be tested without the GUI

Everything below runs on the server and is covered by JUnit or GameTests that call the server API or the commands:
loading and saving every 1.12.2 format; the world and player imports; transport unlock and travel (cost in money and
items, creative players free, locked and missing locations refused, cross-dimension teleport); bank access rules,
opening and upgrading cells (with their costs), and the guarantee that no stored item is ever deleted by a settings
change; mail delivery, the arrival delay, expiry, reading (with its quest), taking money, paying ransom, returning
to the sender and deleting; quest money, donat and mail rewards; `/moneynpc` and the new `/noppes transport|bank|mail`
subcommands. Not testable until stages 3/4: anything the player sees in a screen, moving items into and out of bank
cells and mail slots by hand, the NPC roles' range unlock and speech, and the client mail notification.

## Goals

1. **Money** *(call: in this slice because transport, bank and mail costs need it)*: each player has a coin balance
   and a donation balance (1.12.2 `GameData.Money`/`Donat`) in a `player_money` attachment under the 1.12.2 keys
   (`GameData: {Money: long, Donat: long}`), copied on death. Both balances are clamped to `0..Integer.MAX_VALUE`
   (1.12.2 clamped coins there but donations inconsistently) *(call)*. A payment that cannot be made in full is
   refused, never clamped away *(call)*. The rest of `GameData` (market levels, followers, reach and render distance,
   `IsOP`, `QuestLogIsFast`) is not ported here.
2. **Transport model** (`TransportCategory`, `TransportLocation`) under the 1.12.2 `transport.dat` keys
   (`{lastID, NPCTransportCategories: [{CategoryId, CategoryTitle, CategoryLocations: [{Id, Name, Type, Dimension,
   PosX, PosY, PosZ, CostInv, Cost, NpcUUID(Most/Least), PlayerYaw, PlayerPitch}]}]}`). Each location keeps its whole
   compound, so keys this slice does not read survive a save (2d-3 ruling 2). `Type` 0 = unlocked by visiting, 1 =
   always available ("default"), 2 = unlocked by interaction, as 1.12.2.
3. **Bank model** (`Bank`, `CellSettings`) under the 1.12.2 `bank.dat` keys (`{Data: [{BankID, Username, IsPublic,
   IsWhiteList, IsChanging, Owner, BankCells: [{Ceil, CeilId, StartCeil, MaxCeil, CeilCurrency, CeilUpgrade,
   CeilCurrencyMoney, CeilCurrencyDonat, CeilUpgradeMoney, CeilUpgradeDonat, Free}], BankNamesPlayersAccess}]}`),
   with the two older 1.12.2 forms `Bank.load` still read: `BankCeils` for `BankCells`, and the original CustomNPCs
   form (`StartSlots`, `MaxSlots`, `BankCurrency`/`BankUpgrade` inventories, one cell per currency slot). Bank
   contents (`BankData`) keep the 1.12.2 `.dat` shape `{id, cells: [{ceil, slots, NpcMiscInv: [...]}]}` (older
   `ceils` read too).
4. **Mail model** (`PlayerMail`) under the 1.12.2 keys (`Subject, Sender, Message{pages}, BeenRead, Returned,
   TimeWillCome, TimeWhenReceived, MailQuest, MailItems[{Slot}], Money, Donat, Ransom`), kept whole like the others.
   A mail is identified within a mailbox by `TimeWhenReceived` (1.12.2), kept unique per mailbox on delivery.
5. **Storage** *(call)*: the server-wide definitions are `SavedData` on the overworld, as the 2b `FactionRegistry`:
   `customnpcs_transport` (the `transport.dat` shape) and `customnpcs_banks` (the `bank.dat` shape, plus the public
   banks' contents, 1.12.2 `banks/<id>.dat`, under `PublicData`). Unlike 2d-3's dialogs and quests these were single
   binary files in 1.12.2, never edited by hand, so there is no folder to keep. Per-player state is attachments,
   copied on death: `transport_data` (`TransportData: [{Transport: int}]`), `bank_data` (`BankData: [<bank contents>]`,
   the private banks, 1.12.2 `playerdata/<uuid>/banks/<id>.dat`), `mail_data` (`MailData: [<mail>]`) and
   `player_money`. Mail for a player who is not online waits in a `customnpcs_mail_outbox` `SavedData` keyed by UUID
   and is delivered at their next login *(call: 1.12.2 wrote into the offline player's file)*.
6. **1.12.2 world import** *(call)*: at server start, `customnpcs/transport.dat` and `customnpcs/bank.dat` (each with
   the 1.12.2 `.dat_old` fallback when the main file does not read) and the public `customnpcs/banks/<id>.dat` files
   are imported into their `SavedData` when it has never imported and holds only the defaults (1.12.2 created a
   "Default" category and a "Default Bank"). The `SavedData` records the import time (`Imported1122`); a registry
   that already holds admin data and has never imported logs one warning per start naming the file and is left as
   is. The files are never changed.
7. **1.12.2 player import**: the 2d-3 `LegacyPlayerImport` grows the new sections *(user's direction: extend it, no
   second importer)*: `GameData` → money, `TransportData` → unlocked locations, `MailData` → mailbox, the files in
   `playerdata/<uuid>/banks/*.dat` → private bank contents, and the original CustomNPCs `BankData` list
   (`[{DataBankId, unlockedCeils, UpdatedSlots, BankInv: [{Slot, BankItems{NpcMiscInv}}]}]`) when the file has one.
   The `legacy_import` attachment now records **which sections were handled**; a player imported by 2d-3 (dialogs,
   quests, factions) gets the new sections at their next login, once *(call)*. Same section rule as 2d-3: a section
   fills only an attachment that is absent or holds no data, and the log names imported and kept sections.
8. **Item upgrade** of every 1.12.2 item path in these files through the shared `LegacyItems`: transport
   `CostInv.NpcMiscInv[]`; bank `CeilCurrency`, `CeilUpgrade` (single item compounds), original-form
   `BankCurrency.NpcMiscInv[]` and `BankUpgrade.NpcMiscInv[]`; bank contents `cells[].NpcMiscInv[]` (and `ceils`);
   original player `BankData[].BankInv[].BankItems.NpcMiscInv[]`; mail `MailData[].MailItems[]`. An item that does not
   load is removed and logged once with the file and path (2d-3 ruling 3).
9. **Transport rules** (1.12.2 `RoleTransporter.transport`/`unlock`): `unlock(player, location)` adds the id (no-op if
   known); `travel(player, location)` refuses an unknown location, one that is neither `Type` 1 nor unlocked, one
   whose dimension has no loaded level, and (outside creative) a player short of `Cost` coins or of the `CostInv`
   items (matched by item, components ignored, as 1.12.2 compared item and damage only) *(call)*; otherwise it takes
   the coins and items and teleports the player to the location's position, level, yaw and pitch. Dimension ids map
   -1/0/1 to the nether, overworld and end; any other 1.12.2 id is kept in the data and reported as unusable
   *(call; stage 4's editor will store a level key)*.
10. **Bank rules** (1.12.2 `BankData`, `SPacketBankBuy`, `SPacketBankRegrade`): `access(player, bank)` (a public bank
    with a non-empty list admits the owner, creative players, and the listed players for a whitelist or the unlisted
    ones for a blacklist); `contents(player, bank)` (public → the shared `PublicData`, private → the player's
    `bank_data`); `openCell` (cell 0, or the previous cell `Free` or fully upgraded, or creative; pays `CeilCurrency`,
    `CeilCurrencyMoney`, `CeilCurrencyDonat`; the cell starts at `StartCeil` slots, at most 198); `upgradeCell(n)`
    (grows by n slots up to `MaxCeil`; pays `CeilUpgrade` ×n, `CeilUpgradeMoney` ×n, `CeilUpgradeDonat` ×n); on a
    public bank with an owner only the owner may open or upgrade (creative always). **No stored item is ever deleted
    by these rules or by a settings change** *(call)*: a cell no longer in the settings, or slots above its new
    maximum, stay in the stored contents, hidden from the bank view until the settings allow them again.
11. **Mail rules** (1.12.2 `PlayerMailData`, `ServerTickHandler`, the mail packets): `send(server, uuid, mail)` copies
    the mail, stamps `TimeWhenReceived` (made unique in the mailbox) and a delivery delay of 120–300 seconds; online
    → the mailbox, offline → the outbox. A mail **arrives** when the delay has passed (at once for a creative player);
    mail older than 30 days past arrival is deleted; both checked every 200 ticks. `read` marks it read (once) and then
    starts its `MailQuest`, if any and acceptable; `takeMoney` moves `Money` and `Donat` into the balances (refused
    if a balance would overflow); `payRansom` takes `Ransom` coins (creative free); items can be taken only when no
    ransom is left; `returnToSender` re-sends it (sender suffixed `mailbox.returned`, ransom cleared, unread) to the
    sender's UUID, and with no such player deletes it with the 1.12.2 message; `delete` one, all read, or all.
    Timings are the 1.12.2 defaults as constants *(call: no config file exists yet)*.
12. **Quest and dialog rewards** (the 2d-3 log line goes): at turn-in, `RewardMoney` adds coins and `RewardDonat`
    adds donations *(call: 1.12.2 showed the donat reward in the quest log but never paid it)*; a valid `QuestMail`
    (subject, sender and message set, 1.12.2 `isValid`) is sent to the player, in the 1.12.2 order (XP, money, faction
    points, mail, items, command). `DialogMail` is sent when a dialog is **shown**, the only 1.12.2 trigger, which is
    stage 3/4: this slice adds `Mails.sendDialogMail(player, dialog)` for that code to call and tests it directly;
    `/noppes dialog read` does not send mail (1.12.2 did not either).
13. **Commands.** 1.12.2 had **no** `/noppes` subcommand for transport, bank or mail. Money had the top-level
    `/moneynpc`, ported as `/moneynpc get <money|donat> [<player>]`, `set|add <money|donat> <players> <value>`, `pay
    <player> <value>` (level 0 for `get` on oneself and `pay`; gamemaster for the rest, standing in for the 1.12.2
    permission nodes *(call)*), replies translatable with the 1.12.2 `command.money.*` text because players use it
    *(call)*. New, so admins can see and drive these without screens *(call, like 2d-3's `list`)*:
    `/noppes transport list [<category>]`, `transport unlock|lock <players> <location>`, `transport travel <players>
    <location>` (the NPC rules, costs included); `/noppes bank list`; `/noppes mail list <player>`, `mail send
    <players> <subject> <text>` (sender = the command source's name). Gamemaster, literal English, as 2d-1/2d-3.
14. **Exit tests:** a hand-built 1.12.2 fixture (`transport.dat`, `bank.dat` in the current form, a second `bank.dat`
    in the original form, a public `banks/<id>.dat`, a player `.json` with `GameData`, `TransportData`, `MailData`, a
    private `banks/<id>.dat`, and an older `<uuid>.json` with the original `BankData` list) imports with items
    upgraded; a returning fixture player can travel to an imported location paying its cost, sees their bank cells and
    mail, and an imported quest pays money and sends mail.

## Fixed 1.12.2 bugs

- Mail never arrived for survival players: `addMail` stored `TimeWillCome` as an absolute time while every reader
  treats it as a delay. It is now the delay; an imported mail whose `TimeWillCome` is larger than its
  `TimeWhenReceived` is converted (`TimeWillCome − TimeWhenReceived`).
- The original-form player bank migration in `PlayerBankData.load` was unreachable (it returned when `BankData` was
  not a compound, then tested for a list), and `PlayerDataController`'s old-file move dropped `BankData`: those
  contents are now imported.
- Upgrading a bank cell took the upgrade items only when the cell had an *opening* item (`cs.openStack.isEmpty()`
  tested before removing `upgradeStack`), and checked `CeilUpgradeDonat` once but charged it ×n: both use the
  upgrade cost ×n.
- Settings changes and bank removal deleted players' bank items (`initSettings` dropped cells, `setNewSize` cut
  slots): nothing is deleted (goal 10). Bank ids are no longer reused after a removal (`max + 1`, not the lowest
  free id), so a new bank never shows an old bank's contents *(call)*.
- `/moneynpc get donat` showed the coin balance. Donations clamped to `Long.MAX_VALUE` on `add` and to
  `Integer.MAX_VALUE` on `set`: both `Integer.MAX_VALUE`. `pay` took the sender's coins even when the recipient's
  balance was capped (the difference vanished): now refused.
- `TransportLocation.copy` copied `yaw` into `pitch`.
- The `transporter.hover.not.money` and `transporter.hover.not.item` texts start with broken colour codes (`§Y`,
  `§s`): written with `§c` in `en_us.json`.

## Non-goals (this slice)

- Every screen, container and packet: transporter list, bank cells, mailbox and letter, mail composing and its
  sending cost (`MailCostSendingLetter`), bank and transport editors (stage 3/4). Moving items into and out of bank
  cells and mail slots by hand comes with those containers; this slice has the server rules they will call.
- The NPC roles `RoleTransporter`, `RoleBank`, `RolePostman` (range unlock every 10 ticks, speech and chat bubbles,
  renaming a role when its location is renamed), the mailbox block, the client "new mail" notification, the
  `ShowMoney` overlay: they come with roles and stages 3/4. Their keys on the NPC stay as 2d-2 keeps them.
- Scripting events (`TransporterUseEvent`, `BankUnlockedEvent`, `MailmanEvent`...) and the API (stage 5).
- The auction house and market, which also used mail and money; the rest of `GameData`.
- A config file for currencies, mail timings and coin commission: 1.12.2 defaults as constants until a config
  slice (the currency symbols `€` and `₱` as 1.12.2 `CharCurrencies`/`CharDonation`).
- Resolving bank owner and access names against known players (1.12.2 corrected their case from the `playerdata/`
  names): names are kept as stored and compared ignoring case *(call)*.
- Offline players in commands (2d-1 ruling 5).
- The 2d-3 deferred minor (T2) on malformed dialog `Options`/`Dialogs` entries: nothing in 2d-4 saves dialogs; it
  stays with the stage 3/4 dialog editor *(call)*. The 1.12.2 `factions.dat` import (not done in 2b) stays out too.

## Anti-goals (failure even if it "works")

- **Money or items created or destroyed by a rule.** Every cost is checked in full before anything is taken; a
  credit that would overflow is refused before the debit; taking mail money zeroes the mail before the credit,
  paying ransom debits before clearing; a travel whose level is missing charges nothing.
- **A bank item lost** by import, a settings change, a removed bank or a removed cell.
- **Mail delivered twice or to the wrong player**, or its quest started twice: reading marks the mail read before the
  quest starts, so a quest command that reads it again does nothing; the outbox is emptied for a player before their
  mail is added.
- **An import that runs twice or never.** World files import once into registries holding only defaults; player
  sections import once each, including for players imported by 2d-3.
- **Changing a 1.12.2 file** by loading or importing it.
- **A path that escapes `customnpcs/`.** Bank ids from files name `banks/<id>.dat` only through `NpcFiles.child`;
  a player's files are found by their own UUID only.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21; every API checked in the 21.11.48 sources jar, never from memory.
- Code may be copied only from the 1.12.2 repo (CC BY-NC 3.0) and the NeoForge MDK.
- No new NBT keys on the NPC. Saved state uses the 1.12.2 keys, plus the few new ones this design names:
  `Imported1122`, `PublicData`, the `legacy_import` section list and a mail's `SenderUUID` *(call: lets a returned
  mail find its sender after a rename; 1.12.2 mail without it falls back to the sender name through the server's
  name cache)*.
  *(Superseded at execution by controller ruling T9, see `docs/PORTING_PLAN.md`: returned mail without `SenderUUID`
  no longer falls back to the name cache; it goes to an online player of that name, else stays with the reader.)*
- Reuse from 2d-2/2d-3: `NpcFiles`, `LegacyItems`, `CloneText`, `LegacyPlayerImport` and its `legacy_import`
  attachment, the `NpcAttachments` pattern, the `NpcStoryGameTests` helpers. `CategoryFolder`/`CategoryRegistry`
  do not fit (no folders here) and are not used.
- Commands follow 2d-1/2d-3 (Brigadier, gamemaster unless stated, a `HELP` entry, no custom `ArgumentType`).
- GameTests follow the 2d-3 rules (unique names and tags, cleanup in `finally`, `contains`, private roots, own
  environment for server-wide state).
- File I/O on the server thread; the files are small.

## Left to the builder

- Package layout and whether the rules live in one class per feature or beside the data.
- The exact item paths, confirmed against 1.12.2 `NpcMiscInventory.save`, `Bank.CeilSettings.save`,
  `BankData.getNBT`, `PlayerMail.save`, `PlayerBankData.load`, recorded in the task report.
- Where the teleport lands inside the block (1.12.2 passed the integer position; check `SPacketDimensionTeleport`).
- Fixture contents beyond the plan's list.

## Success criteria

- Copying a 1.12.2 world's `customnpcs/` into a 1.21.11 world: `/noppes transport list` and `/noppes bank list` show
  the old locations and banks; a returning player's `/moneynpc get money` shows their old balance and `/noppes mail
  list <player>` their mail; unconvertible items are logged.
- `/noppes transport travel @p <location>` moves a player who unlocked it and pays its cost.
- A quest with `RewardMoney` and a `QuestMail` pays the coins and delivers the mail.
- The full suite stays green; the porting plan gains a 2d-4 paragraph and its manual runClient checks.
