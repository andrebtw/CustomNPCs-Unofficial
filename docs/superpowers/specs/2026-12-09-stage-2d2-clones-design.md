# Stage 2d-2: Clones — Design

Date: 2026-12-09. Written from the porting plan (`docs/PORTING_PLAN.md`, "Next slices": **2d-2** clones:
`ServerCloneController`, `/noppes clone`, reading 1.12.2 clone files) and the 1.12.2 sources. The user asked for the
design to be written from the plan without a question round, so every choice below not stated in the porting plan is
**the writer's call**, marked *(call)*, and open to the user's review.

1.12.2 sources (read-only): `/home/andre/Documents/CustomNPCs-Unofficial/src/main/java/noppes/npcs/`
- `controllers/ServerCloneController.java` (storage, `cleanTags`, old `clonednpcs.dat` migration)
- `command/CmdClone.java` (`add`, `del`, `list`, `spawn`, `grid`)
- `util/NBTJsonUtil.java` (the clone file text format), `util/Util.java` `sanitizeFilename`/`saveFile`

## Intent

A server admin saves a configured NPC once and spawns copies of it anywhere, by command. Admins who ran CustomNPCs on
1.12.2 can copy their old `customnpcs/clones/` folder into a 1.21.11 world and spawn those NPCs, with their look,
stats, AI settings and inventory intact as far as 1.21.11 allows. This is the server half of clones; the GUI half (the
mob cloner item and its clone browser) comes with the GUI stages.

## Goals

1. **Clone store** (`noppes.npcs.clone.CloneStore` or similar): save, load, list and delete clones by `(tab, name)`.
   Files live where 1.12.2 kept them: `<world>/customnpcs/clones/<tab>/<name>.json`, so an old folder can be copied in
   unchanged.
2. **Read 1.12.2 clone files.** Parse the `NBTJsonUtil` text format and upgrade the 1.12.2 data to what the port's
   `EntityCustomNpc` load code reads:
   - vanilla data (item stacks in the NPC inventory, drops, held/armor items, attributes, effects) through Minecraft's
     own DataFixer from 1.12.2's data version (1343) to the current one *(call: reuse vanilla fixers, do not hand-write
     item conversion)*;
   - CustomNPCs keys that the port renamed or reshaped in stage 2b (see the 2b notes in `PORTING_PLAN.md`) through a
     small, explicit mapping in one class.
   Anything that cannot be converted (an item from a mod that is not installed, a key with no 1.21.11 meaning) is
   dropped with one log line naming the clone and the key; the rest of the NPC still loads.
3. **Write clones in the same text format and layout**, with a `DataVersion` int at the top level so the loader knows a
   file is already 1.21.11 data *(call: a file without `DataVersion` is treated as 1.12.2)*. Writing is atomic (write
   `<name>.json_new`, then replace), as 1.12.2 did.
4. **`cleanTags` on save and spawn**, ported from 1.12.2: drop position, UUID, riding, start position, moving path and
   home dimension; reset the transporter and item-giver ids. A spawned clone is a new entity with a new UUID.
5. **`/noppes clone`** (gamemaster, like every 2d-1 subcommand except `help`), with `help` entries:
   - `clone add <npc> <tab> [<cloneName>]` — save the nearest matching NPC (2d-1 lookup: `NpcNameArgument`, 80 blocks,
     nearest wins). 1.12.2 saved **every** NPC with that name in range under one file, so the last write won; the port
     saves only the nearest *(fix)*.
   - `clone del <cloneName> <tab>` — remove; error if missing.
   - `clone list <tab>` — list names (1.12.2 framing lines kept).
   - `clone spawn <cloneName> <tab> [<pos>] [<newName>]` — spawn one, centred on the block (as 2d-1 `npc create`), start
     position = that block, home dimension = the source's level (2d-1 ruling 4).
   - `clone grid <cloneName> <tab> <length> <width> [<pos>] [<newName>]` — spawn length × width copies one block apart,
     each standing on the first solid block found from 2 below up to 8 above its column (1.12.2 search).
   - `<pos>` is a vanilla `BlockPosArgument` (`~` works). The 1.12.2 `world:x,y,z` syntax is replaced by vanilla
     `/execute in <dimension> run noppes clone …` *(call)*. `<tab>` and clone names tab-complete from the store.
6. **Exit tests:** a 1.12.2 fixture clone file loads and spawns with its name, skin, stats, AI settings, faction and
   inventory items; a native clone round-trips (add → spawn → same data, new UUID, new start pos); `del`/`list`/`grid`
   behave as specified.

## Fixed 1.12.2 bugs

- A tab that is not a number silently became tab 0 (and logged a stack trace): now a Brigadier integer error.
- `spawn`/`grid` refused position 0,0,0 ("Location needed"): removed.
- `add` wrote every same-named NPC in range to one file: only the nearest is saved.
- `del` threw an untranslated `message.mod.error`: now `Clone "<name>" not found in tab <tab>`.
- `%` vs `_` handling differed between `add` and `spawn`: all names go through the 2d-1 rules (`_`/`%` also match a
  space).

## Non-goals (this slice)

- The mob cloner item, its GUI, the client clone list and every clone packet (stage 3/4).
- The scripting `ICloneHandler` API (scripting stage).
- Clone-based spawner jobs (`JobSpawnerCloneData`), `CloneSpawnData` natural spawning, soulstones, the mounter.
- The pre-1.12 `clonednpcs.dat` migration that 1.12.2 still carried *(call: no 1.21.11 user can have that file
  without also having the 1.12.2 folder format)*.
- Importing the rest of `customnpcs/` (dialogs, quests): 2d-3.

## Anti-goals (failure even if it "works")

- **A clone name that escapes the clones folder.** Names come from commands (and later from players through the GUI):
  `..`, `/`, `\`, drive letters, colour codes and control characters must never reach the file system. Every path is
  resolved and checked to stay under `<world>/customnpcs/clones/`.
- **A broken old file that stops the server or other clones.** A malformed or partly convertible file gives an error
  for that clone only.
- **Silent data loss on import.** Every dropped key or item is logged once per clone.
- **One command that stalls the server.** `grid` is capped *(call: length and width 1–32, at most 1024 NPCs)*.
- **Changing a 1.12.2 file in place.** Loading an old file never rewrites it; only `add` (which writes native data)
  replaces a file.

## Constraints

- NeoForge 21.11.48, Minecraft 1.21.11, Java 21; check every API in the 21.11.48 sources jar, never from memory.
- Code may be copied only from the 1.12.2 repo (CC BY-NC 3.0) and the NeoForge MDK.
- The NPC's own save format is the port's (stage 2b); the importer adapts old data to it, never the other way round.
- No new NBT keys on the NPC.
- Commands follow 2d-1: Brigadier, `Component.literal` English replies, literal error messages, gamemaster.
- GameTests follow the 2d-1 rules: parallel-safe names, clone names unique per test, files written by a test deleted in
  `finally`. The store takes its root folder as a constructor argument so unit tests can use a temp folder *(call)*.
- File I/O happens on the server thread; clone files are small.

## Left to the builder

- Class and package names, and whether the store is a field on a server-lifetime object or created per command.
- The exact 1.12.2 → 1.21.11 key mapping: derive it from the 1.12.2 `writeEntityToNBT` paths and the port's 2b load
  code, and record it in the plan.
- The valid tab range: take it from the 1.12.2 clone GUI (`GuiNpcMobSpawner` or equivalent) and record it.
- How the 1.12.2 fixture file is built: by hand, in the exact `NBTJsonUtil` text format, covering at least display,
  stats, AI, faction, one inventory item, one drop and one armor item.
- Whether the text parser is ported from `NBTJsonUtil` or rewritten against its grammar (it must read every value form
  that `NBTJsonUtil` writes, including typed arrays).

## Success criteria

- Copying a 1.12.2 `clones/` folder into a 1.21.11 world and running `/noppes clone spawn <name> <tab>` produces the
  NPC, with anything unconvertible logged.
- `add` then `spawn` reproduces an NPC's data exactly, apart from the fields `cleanTags` drops.
- The full suite stays green; the porting plan gains a 2d-2 paragraph and its manual runClient checks.
