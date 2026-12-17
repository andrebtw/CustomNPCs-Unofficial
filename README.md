# Custom NPCs (Unofficial) for NeoForge 1.21.11

A port of [CustomNPCs-Unofficial](https://github.com/BetaZavr/CustomNPCs-Unofficial), the 1.12.2 Forge mod by
Noppes, Goodbird and BetaZavr, to **NeoForge for Minecraft 1.21.11**.

Custom NPCs lets server owners and map makers place non-player characters that talk, fight, trade, give quests,
patrol, guard, carry players across the world and run scripts. The 1.12.2 mod is still widely used, but it is stuck
on a nine-year-old Minecraft. This project brings it to 1.21.11 while keeping the parts that matter to existing
worlds: the same mod id (`customnpcs`), the same `noppes.npcs` packages for scripts, and importers for the data that
1.12.2 kept in a world's `customnpcs/` folder.

> **Status: work in progress, not playable yet.** The server side is far along; there are no editing screens yet,
> so NPCs are configured by command and NBT for now. Don't use it on a world you care about.

## Progress

<p align="center">
  <img src="docs/progress.svg" alt="Port progress: about 22%. Scaffold 100%, server core 65%, networking 0%, GUIs and rendering 2%, scripting 0%." width="840">
</p>

| Stage | What it covers | Weight | Done |
|---|---|---:|---:|
| 1. Scaffold | Build, mod loading, registries | 2 | 100% |
| 2. Server core | NPC entity, its data, AI, combat, `/noppes`, world controllers, items, blocks, roles | 30 | 65% |
| 3. Networking | The ~320 client/server packets | 9 | 0% |
| 4. GUIs and rendering | Every screen, the widget toolkit, containers, model parts and animation | 44 | 2% |
| 5. Scripting | The script API, Nashorn engine, wrappers and events | 15 | 0% |

**How the estimate is made:** each stage is weighted by how much of the 1.12.2 code (about 210,000 lines) it
replaces, and multiplied by how much of that stage is done. Screens and rendering are almost half of the old mod, so
the number moves slowly until stage 4 starts. Treat it as a rough guide, not a promise.

## What works today

Everything below runs on the server and is covered by automated tests. It can be used through commands; the screens
come in stages 3 and 4.

- **NPCs:** the `customnpcs:customnpc` entity with its 1.12.2 save format (name, title, skin, size, stats, inventory,
  AI settings), a humanoid renderer with skins, the NPC Wand.
- **Combat:** factions and their relations, targeting, melee and ranged attacks with projectiles, damage,
  resistances, death, loot and XP drops, respawning.
- **Movement:** standing, home points, wandering, moving paths, doors, water, shelter from sun and rain, mounts,
  flying and swimming NPCs.
- **Commands:** `/noppes npc | faction | clone | dialog | quest | transport | bank | mail | slay | config`, and
  `/moneynpc` for player balances.
- **Clones:** the server clone store, compatible with 1.12.2 clone files.
- **Dialogs and quests:** loading, quest progress (kill, area kill, craft, item, dialog, location, manual), turn-in,
  rewards in items, XP, faction points, money and mail.
- **Transport, banks and mail:** transport locations with unlocks and paid travel, banks with cells that open and
  upgrade, a mailbox with delivery delay, ransom, return to sender and offline delivery, player money.
- **Blocks and tools without screens:** waypoint blocks that complete quest objectives, border blocks that push players
  back (with availability conditions), redstone blocks that react to players, soulstones that store and release
  mobs, the cloner, the pather and the teleporter. They are set up with `/data merge block` and `/give`. The mailbox
  and carpentry bench can be placed but have no screen or model yet.
- **Jobs without screens:** guard, healer, farmer, follower, chunk loader, conversation, item giver and spawner. They
  are set up with `/data merge entity` on the 1.12.2 keys, and 1.12.2 clones keep their job.

### Moving a 1.12.2 world over

Minecraft cannot open a 1.12.2 world in 1.21.11, but the mod's own data can come along. Copy the old world's
`customnpcs/` folder into the new world. On the next start the mod imports, once:

- dialogs and quests (kept in their 1.12.2 folders, still editable as files),
- transport locations and banks (`transport.dat`, `bank.dat`, `banks/`),
- each returning player's progress at their next login: read dialogs, quests, faction points, money, unlocked
  locations, bank contents and mail.

Items are upgraded to their 1.21.11 ids. The 1.12.2 files are never changed, and anything that can't be converted is
named in the server log.

## What doesn't work yet

- No screens: no NPC editor, dialog window, quest log, trader, bank or mailbox screens (stages 3 and 4).
- No NPC roles yet (trader, follower, companion, transporter, banker...), and no job editors. The bard plays no
  music, and the puppet and builder jobs keep their data but do nothing.
- The mounter and scripter items do nothing yet; mailbox and bench are placeholders; no crafting recipes (use the
  creative tab or `/give`); no editors for the waypoint, border, redstone, cloner or pather settings.
- No scripting (stage 5).
- Custom body parts and animations (stage 4).

## Building and testing

Requires JDK 21.

```sh
./gradlew build              # jar in build/libs/
./gradlew test               # JUnit tests
./gradlew runGameTestServer  # in-game GameTests on a headless server
./gradlew runClient          # dev client
./gradlew runServer          # dev server
```

Current suite: **306 JUnit tests and 616 GameTests**, all passing.

## How the port is made

The 1.12.2 source is the reference. Each subsystem is rewritten against 1.21.11 types rather than copied wholesale;
only code with no Minecraft dependencies is copied over. Work is done in small slices, each with a written design,
a test-first plan and a review.

- [docs/PORTING_PLAN.md](docs/PORTING_PLAN.md): the stage plan, every slice done so far, its decisions and its
  known gaps.
- [docs/superpowers/specs/](docs/superpowers/specs/) and [docs/superpowers/plans/](docs/superpowers/plans/): the
  design and plan for each slice.

## License and credits

CC BY-NC 3.0, the same as the original mod. The Gradle wrapper and build template come from the NeoForged MDK (MIT,
see `MDK_TEMPLATE_LICENSE.txt`).

Custom NPCs was created by Noppes. CustomNPCs-Unofficial is maintained by BetaZavr, with work by Goodbird. This port
is an unofficial, independent project.
