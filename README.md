# WT OneBlock

A single block that keeps coming back. Break it and it turns into the next block of its current phase; finish a phase and it moves on to the next one. Everything is data-driven, so modpacks set the content.

NeoForge 1.21.1 · MIT · no dependencies.

## Starting a OneBlock

- Place a **OneBlock Core** (`wt_oneblock:core`), by hand, in an island template, or with `/setblock`. It registers itself and turns into the first block of the active progression.
- Or run `/wtoneblock create <pos>`.

Each OneBlock tracks its own phase and progress, so every island on a server progresses separately.

## Data format

### Progression: `data/<ns>/wt_oneblock/progression/<id>.json`

```json
{
  "priority": 100,
  "phases": ["mypack:meadow", "mypack:caves", "mypack:nether"],
  "legacy": { "oneblock.phases.00": "mypack:meadow" }
}
```

- The highest `priority` wins. The built-in `wt_oneblock:default` progression has priority 0, so any pack progression replaces it.
- The last phase repeats forever.
- `legacy` is optional. It maps phases from the old OneBlock mod; without it, old phases map by number.

### Phase: `data/<ns>/wt_oneblock/phase/<id>.json`

```json
{
  "name": "The Meadow",
  "description": "Grass, flowers and your first trees.",
  "length": 120,
  "first": [ { "type": "block", "block": "minecraft:grass_block" } ],
  "pool": [
    { "type": "block", "block": "minecraft:oak_log[axis=y]", "weight": 14 },
    { "type": "chest", "loot_table": "mypack:chests/meadow", "weight": 3, "min": 2 },
    { "type": "mob", "entity": "minecraft:sheep", "count": 2, "weight": 2, "max": 4 },
    { "type": "suspicious", "block": "minecraft:suspicious_sand", "loot_table": "mypack:chests/dig" }
  ],
  "end_reward": "mypack:chests/meadow_reward"
}
```

| Field | Meaning |
|---|---|
| `name`, `description` | Plain text or a text component (`{"translate": "..."}`). |
| `length` | How many breaks it takes to finish the phase. |
| `first` | Blocks placed in order at the start of the phase. |
| `pool` | The weighted random pool used after `first`. |
| `weight` | Relative chance of an entry. Defaults to 1. |
| `min` | Guaranteed number of times the entry appears in a phase. |
| `max` | Cap on how many times the entry can appear in a phase. 0 means no cap. |
| `end_reward` | Optional. A chest with this loot table becomes the first block of the next phase. |

Entry types:

- `block`
- `chest`
- `suspicious`
- `mob`: spawns the mob on top of the block and places a block from the pool.

Entries for blocks or mobs that aren't installed are skipped with a log warning, so packs can list optional compat freely.

### Phase additions: `data/<ns>/wt_oneblock/phase_addition/<any>.json`

```json
{ "phase": "mypack:caves", "pool": [ { "type": "block", "block": "create:zinc_ore", "weight": 6 } ] }
```

Use this to add entries to another pack's phase without replacing it.

## Advancements

`wt_oneblock:phase_entered` fires for players near a OneBlock when it enters a phase:

```json
{ "trigger": "wt_oneblock:phase_entered", "conditions": { "phase": "mypack:caves" } }
```

## Commands

| Command | Who | What it does |
|---|---|---|
| `/wtoneblock info` | anyone | Phase and progress of the nearest OneBlock. |
| `/wtoneblock list` | ops | Every OneBlock. |
| `/wtoneblock create <pos>` | ops | Start a OneBlock. |
| `/wtoneblock remove <pos>` | ops | Stop tracking a OneBlock. |
| `/wtoneblock setphase <phase>` | ops | Move the nearest OneBlock to a phase. |
| `/wtoneblock setprogress <n>` | ops | Set progress in the current phase. |

## Behaviour notes

- Sand and gravel never fall out of the OneBlock.
- Drops and XP are lifted onto the top of the new block.
- Blocks lost to explosions, pistons or endermen come back within 2 seconds. This doesn't count as progress.
- Breaks cancelled by claim or protection mods don't count.

## Coming from the old OneBlock mod

The old mod's marker block (`oneblock:one_stone`) loads as the core. On first start, positions and progress are imported once from `<world>/data/oneblock.dat`; the old file is left untouched.

## Building

```
./gradlew build              # jar in build/libs
./gradlew runGameTestServer  # 11 game tests
```
