# Stage 2d-3: Dialogs and Quests — Design

Date: 2026-12-11. Written from the porting plan (`docs/PORTING_PLAN.md`, "Next slices": **2d-3** dialogs and quests:
controllers, `SavedData`, import of the 1.12.2 `customnpcs/` folder, `/noppes dialog|quest`) and the 1.12.2 sources. The
user asked for the design without a question round, so every choice below that the porting plan does not state is **the
writer's call**, marked *(call)*, and open to the user's review.

1.12.2 sources (read-only): `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`
- `controllers/DialogController.java`, `controllers/QuestController.java` (folder storage, ids, categories)
- `controllers/data/{Dialog,DialogOption,DialogCategory,Quest,QuestCategory,QuestData,PlayerDialogData,PlayerQuestData,
  FactionOptions,FactionOption}.java`
- `client/gui/util/quests/{QuestInterface,QuestObjective}.java` (objectives: despite the package, server logic)
- `controllers/PlayerQuestController.java` (start, accept rules, finish, forget)
- `packets/server/SPacketQuestCompletionCheck.java` (turn-in: rewards, XP, faction points, command, next quest)
- `ServerEventsHandler.java` `doKillQuest`, `ScriptPlayerEventHandler.java` `doCraftQuest`/pickup/toss checks
- `command/CmdDialog.java`, `command/CmdQuest.java`
- `controllers/PlayerDataController.java`, `controllers/data/PlayerData.java` (the `playerdata/` folder)

## Intent

A server admin who ran CustomNPCs on 1.12.2 copies the old world's `customnpcs/dialogs/`, `customnpcs/quests/` and
`customnpcs/playerdata/` folders into a 1.21.11 world. The dialogs and quests load, with their items upgraded, and each
returning player keeps the dialogs they read and the quests they had started or finished. Quests run on the server: an
admin starts one for a player by command, the player kills, crafts or gathers what it asks, and the quest completes and
pays out. This is the server half of dialogs and quests. Opening a dialog, picking an option, the quest log and turning a
quest in at an NPC need screens and packets and wait for stages 3 and 4.

## Goals

1. **Data model** for dialogs (`Dialog`, `DialogOption`, `DialogCategory`) and quests (`Quest`, `QuestObjective`,
   `QuestCategory`) under the 1.12.2 NBT keys. The model reads the keys this slice uses into fields and keeps **every
   other key of the file unchanged** (availability, mail, sounds, textures, compass, completer NPC, started-NPC list...),
   so a file loaded and saved again loses nothing *(call)*. Both 1.12.2 quest formats load: the `Tasks` list and the
   older `Type`-based keys (`QuestDialogs`, `QuestLocation(2,3)`, `QuestManual`, `Items`), as 1.12.2
   `QuestInterface.load` does; the older dialog option key `Dialog` (one id) loads as a one-entry `Dialogs` list.
2. **Storage where 1.12.2 kept it:** `<world>/customnpcs/dialogs/<category>/<id>.json` and
   `<world>/customnpcs/quests/<category>/<id>.json`, in the `NBTJsonUtil` text format (2d-2 `CloneText`). A file without
   a top-level `DataVersion` is 1.12.2 data; its items are upgraded on load and the file itself is never rewritten by
   loading (2d-2 ruling 3). Saving writes native data with `DataVersion`, atomically (2d-2 `.json_new` then move).
3. **No `SavedData` for dialogs and quests** *(call; the porting plan said `SavedData`)*. The folder is the store, as
   in 1.12.2: admins can copy and edit files, `reload` re-reads them, the file name is the id. A `SavedData` copy would
   be a second source of truth. Player progress is **per player, in data attachments** (as 2b `PlayerFactionPoints`),
   not in a world `SavedData` or the 1.12.2 `playerdata/` files.
4. **Registries** (the 1.12.2 controllers), one each for dialogs and quests, built per server on `ServerStartingEvent`
   from the folders and rebuilt by `reload`. Lookup by id, by category, and quests by title (ignoring case, 1.12.2
   `getQuestFromName`). Saving a new dialog or quest allocates `max id + 1`. Categories are identified by folder name;
   1.12.2's per-load category ids are not kept *(call)*.
5. **1.12.2 item upgrade** for every item path in these files (quest objective items, quest rewards in both 1.12.2
   formats, dialog and quest mail items, availability item lists), through the 2d-2 DataFixer path, shared with the
   clone upgrader instead of copied. An item that does not load is removed and logged once with the file and path.
6. **Player data:** `PlayerDialogData` (`DialogData: [{Dialog:int, OptionRead:int[]}]`) and `PlayerQuestData`
   (`QuestData: {ActiveQuests: [{Quest, QuestCompleted, StartIn, ExtraData{Targets, Crafts, Locations}}],
   CompletedQuests: [{Quest, Date}]}`) as player attachments under the 1.12.2 keys, copied on death.
7. **Quest logic on the server** (1.12.2 `PlayerQuestController`, `QuestInterface`, `QuestObjective`, turn-in packet):
   - start: the quest must be set up (has objectives; item objectives have an item; dialog objectives point to an
     existing dialog) and, unless forced, acceptable (not active; finished only if repeatable and its timer passed:
     `REPEATABLE` always, `MCDAILY` 24000 and `MCWEEKLY` 168000 overworld game ticks, `RLDAILY` 1 day and `RLWEEKLY` 7
     days of wall-clock time);
   - progress per objective type: `KILL` and `AREAKILL` on a kill (target matched by entity type id, by display name,
     or for an NPC by its title when `TargetTitle`; `TargetPart` allows a substring; `AREAKILL` also counts for other
     players within `Range`), `CRAFT` on crafting, `ITEM` from the inventory, `DIALOG` from the read dialogs,
     `LOCATION` and `MANUAL` only by command in this slice (the waypoint block comes with blocks) *(call)*;
   - order by `Step`: 0 every objective, 1 in order (an objective counts only after the one before it is done), 2 any
     one objective completes the quest;
   - completion: the quest is marked completed. **`Instant` quests are turned in on the server at once** *(call: 1.12.2
     asked the client, which opened the completion screen and sent the turn-in back)*; `Npc` quests stay completed
     until an NPC turn-in exists (stage 3/4) or an admin finishes them;
   - turn-in: take the items of `ITEM` objectives with `LeaveItem`, reward items by `RewardType` (`ALL` every rolled
     drop, `RANDOM_ONE` one of them, `ONE_SELECT` nothing until the choice screen exists, as 1.12.2 did with no choice),
     drop chance raised by the player's luck (the 1.12.2 curve), XP with the orb pickup sound, faction points (with the
     1.12.2 messages unless the faction is hidden), the quest command, then finish (forget the listed dialogs and
     quests, and the dialog objectives, for a repeatable quest) and start the next quest if any;
   - player messages (new quest, kill/craft progress, completed, finished, faction points) are translatable, with the
     1.12.2 English text added to `en_us.json` *(call: commands reply in literal English as 2d-1, but these reach
     players)*.
8. **Import of 1.12.2 player data** *(call)*: at a player's first login after this slice, if the world has
   `customnpcs/playerdata/<uuid>/<name>.json` (1.12.2 Unofficial) or `customnpcs/playerdata/<uuid>.json` (older
   1.12.2), its `DialogData`, `QuestData` and `FactionData` sections fill the player's attachments (crafted items in
   `ExtraData` upgraded). A player whose attachments already exist is never imported again; the file is not changed.
9. **`/noppes dialog`** (gamemaster): `read <players> <dialog>`, `unread <players> <dialog>`, `reload`, and `list
   [<category>]` *(call: new, no GUI yet to see ids)*. **`/noppes quest`** (gamemaster): `start`, `finish`, `stop`,
   `remove` (`<players> <quest>`), `objective <player> <quest> [<objective> [<value>]]` (`+n`/`-n` relative), `reload`,
   and `list [<category>]` *(call)*. `<quest>` is an id or a title (quoted if it has spaces) and tab-completes both;
   `<dialog>` is an id. Players are online players and selectors, as 2d-1.
10. **Exit tests:** a hand-built 1.12.2 fixture folder (dialogs, quests in both formats, one player file) loads with
    items upgraded and cross references intact; a returning fixture player keeps read dialogs, an active kill quest with
    its count and a finished quest; a quest started by command completes by killing, crafting or gathering and pays its
    rewards; every command behaves as specified.

## Fixed 1.12.2 bugs

- Duplicate ids across categories kept whichever folder the file system listed first: folders are now read in sorted
  order (case-insensitive, then natural), the first wins and the loser is logged.
- `saveQuest` logged "Error rename" when the rename **succeeded** (inverted test): writes are atomic and log only failures.
- `quest start` replied "started" even when the quest was not set up or the start was refused: now an error.
- `quest objective <value>` never checked completion, so a quest set complete by command stayed open until some other
  event: the completion check runs after every change. `dialog read` likewise checks the player's quests.
- Kill progress messages used the 1.12.2 entity name keys (`entity.Zombie.name`), which 1.21.11 lacks: the entity's
  display name is used.

## Non-goals (this slice)

- Opening dialogs (`dialog show`, NPC dialog lists, `EntityDialogNpc`), dialog options run on click, availability
  checks, dialog sounds/textures/GUI settings (`dialog_gui_settings.dat`), the quest log, completion text and reward
  choice screens, NPC turn-in for `Npc` quests, quest compass/minimap points, achievement toasts, every packet (stage 3/4).
  These keys are loaded and saved unchanged.
- Money (`RewardMoney`, `RewardDonat`) and mail (`QuestMail`, `DialogMail`) rewards: logged as skipped until 2d-4 ports
  money and mail *(call)*. The mail items are still upgraded on load.
- The `LOCATION` waypoint block, scripted quest and dialog events and the `IDialogHandler`/`IQuestHandler` API.
- The 1.12.2 default "Villager" dialogs and "Village" quest written into a new world: they demo the GUI, so they come
  with it; loading never creates the folders, so that stage can still detect a fresh world *(call)*.
- The pre-folder `dialog.dat` / `quests.dat` migration that 1.12.2 still carried (2d-2 ruling 9 reasoning).
- Offline players in commands (2d-1 ruling 5); the rest of the 1.12.2 `playerdata/` file (banks, mail, transport,
  item giver, compass, game data).

## Anti-goals (failure even if it "works")

- **A path that escapes the store.** Category names come from folders now and from players through the GUI later:
  every path is resolved under `<world>/customnpcs/dialogs|quests/` with the 2d-2 name rules; a player file is found by
  the player's own UUID only.
- **One broken file stops the load.** A malformed dialog or quest gives one error naming the file; the rest load.
- **Silent data loss on import.** Every dropped item, unknown objective type or duplicate id is logged once per file.
- **Progress counted twice or for the wrong player.** One kill counts once per objective per player; `AREAKILL`
  never counts twice for the killer.
- **A quest command that stalls the server.** Item checks run only for players with an active `ITEM` objective, at
  most once a second.
- **Changing a 1.12.2 file in place** by loading or importing it.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21; check every API in the 21.11.48 sources jar, never from memory.
- Code may be copied only from the 1.12.2 repo (CC BY-NC 3.0) and the NeoForge MDK.
- No new NBT keys on the NPC; dialog and quest files keep the 1.12.2 keys; player attachments use the 1.12.2 keys.
- Commands follow 2d-1/2d-2: Brigadier, literal English replies and errors, gamemaster, a `HELP` entry, a registered
  custom `ArgumentType` if any (none is planned).
- GameTests follow the 2d-1/2d-2 rules (unique names, cleanup in `finally`, `contains` not sizes). Stores and
  registries take their root folder as a constructor argument, so tests can use a private folder *(call)*; tests that
  `reload` the server registries run in their own environment because reload is server-wide.
- File I/O on the server thread; the files are small.

## Left to the builder

- The exact item paths, confirmed against 1.12.2 `Availability.save`, `PlayerMail.save`, `DropSet.save` and
  `QuestObjective.getNBT`, recorded in the plan's task report.
- The fixture contents beyond what the plan lists.
- Whether the turn-in and progress code live in one class or two.

## Success criteria

- Copying a 1.12.2 world's `customnpcs/{dialogs,quests,playerdata}` into a 1.21.11 world: `/noppes quest list` shows the
  quests, a returning player's progress is there, and unconvertible items are logged.
- `/noppes quest start @p <kill quest>` and killing the targets completes an `Instant` quest and gives its rewards.
- The full suite stays green; the porting plan gains a 2d-3 paragraph and its manual runClient checks.
