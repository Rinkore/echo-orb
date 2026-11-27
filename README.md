# Echo Orb (回声球)

**Echo Orb** is a *Noita*-inspired programmable projectile & physics automation mod for **Minecraft 1.20.1 (Forge 47.x)**.

Instead of casting spells from a static wand, every **bounce** draws a cast block from your orb's rune deck — combining kinetic physics, spatial mobility, redstone contraptions, automated farming, and metaprogramming!

## Core Features

- **Noita-Style Deck Engine (`OrbDeckEngine`)**:
  - Ordered & Shuffle orbs (Shuffle orbs receive Capacity +2, Max Resonance ×1.25, and Wrap Delay -1 compensation).
  - Spell Wrapping, `AlwaysCast` inscriptions, `WrapDelay` ghost-spin state, and lazy resonance regeneration.
  - 4 Recovery Modes: `Consumable (NONE)`, `Drop`, `Loyalty Return`, and `Void Teleport`.
- **52 Programmable Runes across 4 Categories**:
  - **Active (19)**: Shockwave, Singularity Pull, Excavate 3×3, Precision Mine, Blink Teleport, Swap Position, Grapple Pull, Void Platform, Time Slow, Glimmer Beacon, Echo Radar, Redstone Pulse, Mechanical Toggle, Vitality Pulse, Area Harvest, Magnet Pickup, Sponge Absorb, Obsidian Condense, Healing Wave.
  - **Modifiers (15)**: Speed Boost, Air Brake, Brief Hover, Homing, Ground Hug, Phase Through, Power/Area/Duration Amplifiers, Resonance Throttle, Precision Focus, Terrain Protect, Silk Touch, Fortune II, Ally Exempt.
  - **Multicast & Split (8)**: Double/Triple/Quad Cast, Full Salvo, Split ×2/×3, Star Burst, Cluster Split.
  - **Triggers & Metaprogramming (10)**: On-Hit, Mid-Air Timer, Deathrattle, Material Sensor, Alpha, Omega, Echo Repeat, Resonance Branch, Blood Pact, Force Reshuffle.
- **Portable Weaving & Orb Weaving Bench**:
  - `Shift + Right-Click` any orb in hand for instant portable rune weaving with a live **Cast Block Preview Bar**.
  - Place an **Orb Weaving Bench** to **Imprint** (duplicate runes with Blank Runes + XP), **Reforge** orb stats, **Expand** socket capacity (up to 16), or **Extract** `AlwaysCast` runes.
- **Multiplayer & Server Safety**:
  - Cross-dimension / chunk-unload / logout orb recovery `SavedData` insurance.
  - Territory protection via `BlockEvent.BreakEvent` & `player.mayInteract`.
  - Anti-duplication split limits, speed cap (`2.5 blocks/tick`), bounce debounce, and deck draw bounds.

## Survival Progression

- **Crafting**: Craft `Consumable Echo Orbs`, `Apprentice Echo Orbs`, `Blank Resonance Runes`, `Orb Weaving Bench`, and Tier 1–2 runes using vanilla materials (Amethyst, Slime, Redstone, Ender Pearls).
- **Exploration Loot**: Discover randomized `Resonant (Return)` and `Void (Teleport)` orbs alongside Tier 3–4 runes in Mineshafts, Dungeons, Temples, Strongholds, Ancient Cities, and End Cities.

## License

MIT License
