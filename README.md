# Echo Orb (回声球)

**Echo Orb** is a *Noita*-inspired programmable projectile & physics automation mod for **Minecraft 1.20.1 (Forge 47.x)**.

Instead of casting spells from a static wand, every **bounce** draws a cast block from your orb's rune deck — combining kinetic physics, spatial mobility, redstone contraptions, automated farming, and metaprogramming!

## Core Features

- **Noita-Style Deck Engine (`OrbDeckEngine`)**:
  - Ordered & Shuffle orbs (Shuffle orbs receive Capacity +2, Max Resonance ×1.25, and Wrap Delay -1 compensation).
  - Spell Wrapping, `AlwaysCast` inscriptions, `WrapDelay` ghost-spin state, and lazy resonance regeneration.
  - 5 Recovery Modes: `Consumable (NONE)`, `Drop`, `Loyalty Return`, `Void Teleport`, and `Self-Destruct`.
- **64 Programmable Runes across 4 Roles and 15 Schools**:
  - **Main (19)**: Force (Shockwave, Singularity Pull, Time Slow), Mobility (Blink, Swap, Grapple, Void Platform), Terrain (Excavate, Precision Mine, Sponge, Obsidian), Apparatus (Beacon, Radar, Redstone, Toggle), Vitality (Growth, Harvest, Magnet, Healing).
  - **Support (14)**: Amplify (Power/Area/Duration), Multicast (Double/Triple/Quad), Split (×2/×3/Star/Cluster), Harvest (Silk Touch/Fortune), Ward (Terrain Protect/Ally Exempt).
  - **Modifier (24)**: Kinetics (speed, elasticity, gravity, bounce, hitbox, aiming), Phase (fluid, pierce, phase-through), Recovery (Drop/Return/Teleport/Self-Destruct), Ward (Orb Isolation).
  - **Echo (7)**: Trigger (On-Hit/Timer/Deathrattle/Sensor), Metaprogramming (Alpha/Omega/Repeat).
- **Portable Weaving & Orb Weaving Bench**:
  - `Shift + Right-Click` any orb in hand for instant portable rune weaving with a live **Cast Block Preview Bar**.
  - Place an **Orb Weaving Bench** to **Imprint** (duplicate runes with Blank Runes + XP), **Reforge** orb stats, **Expand** socket capacity (up to 16), or **Extract** `AlwaysCast` runes.
- **Multiplayer & Server Safety**:
  - Cross-dimension / chunk-unload / logout `SavedData` insurance for recoverable orbs (`NONE` and `DESTROY` are intentionally not insured).
  - Territory protection via `BlockEvent.BreakEvent` & `player.mayInteract`.
  - Anti-duplication split limits, speed cap (`2.5 blocks/tick`), bounce debounce, and deck draw bounds.

## Rune Taxonomy: Role ≠ Stack Group

Rune classification uses three independent layers so that "same category" is never mistaken for "cannot stack":

- **Role (4)** — Main / Support / Modifier / Echo. Describes where the rune acts. **Never restricts stacking.**
- **School (15)** — Force, Mobility, Terrain, Apparatus, Vitality, Amplify, Multicast, Split, Harvest, Ward, Kinetics, Phase, Recovery, Trigger, and Metaprogramming. Gives each rune a fine-grained name color and grid border. **Never restricts stacking.**
- **Stack Group (3)** — Recovery, Split, and Fluid, plus same-name uniqueness. This is the **only** real stacking restriction.

A rune's tooltip therefore reads `Role: ... (the role itself does not restrict stacking)` and separately states its stacking rule. Hovering a recovery rune in the backpack highlights other recovery runes with a red border.

See [docs/rune-taxonomy.md](docs/rune-taxonomy.md) for the full 15-school palette, every member rune, and the stacking matrix.

## Survival Progression

- **Crafting**: Craft `Consumable Echo Orbs`, `Apprentice Echo Orbs`, `Blank Resonance Runes`, `Orb Weaving Bench`, and Tier 1–2 runes using vanilla materials (Amethyst, Slime, Redstone, Ender Pearls).
- **Self-Destruct Protocol**: A Tier 2 recovery rune (`Blank Rune + Amethyst Shard + Gunpowder`) that destroys the orb on recovery, salvages up to 4 amethyst shards from remaining durability, and safely ejects carried items.
- **Exploration Loot**: Discover randomized `Resonant (Return)` and `Void (Teleport)` orbs alongside Tier 3–4 runes in Mineshafts, Dungeons, Temples, Strongholds, Ancient Cities, and End Cities.

## License

MIT License
