# Echo Orb (回声球)

Echo Orb turns throwable, bouncing orbs into programmable tools for **Minecraft 1.20.1 / Forge 47.x**. Use them to move items and entities, tend crops, work terrain, or control redstone. Runes do not deal direct damage.

## Program and throw an orb

Hold an orb and **sneak + right-click** to open its rune backpack. This is the only interface for programming runes and managing nested orbs; no workbench is needed. Right-click without sneaking to throw the orb, or load it into a dispenser.

Craft a Consumable or Apprentice Echo Orb to get started, or look for Resonant and Void Echo Orbs and advanced runes in structure chests. All four orb types stack to **one** and share **1,000 durability**, **0.65 elasticity**, and **0.045 gravity**. Install modifier runes to change the flight or recovery behavior. The orb tooltip shows the effective values with your installed modifiers.

| Orb | Starting grid | Base bounces | Base spread | Base launch speed (blocks/tick) |
| --- | --- | ---: | ---: | ---: |
| Consumable | 2×2 | 1 | 15° | 0.9 |
| Apprentice | 3×3 | 1 | 10° | 1.0 |
| Resonant | 4×4 | 2 | 5° | 1.1 |
| Void | 5×5 | 2 | 5° | 1.25 |

## Read the spatial grid

| Rune role | What it does |
| --- | --- |
| **Main** | Performs an action, such as mining a block or speeding up the orb. Main nodes are read left to right, top to bottom, as the orb bounces. |
| **Support** | Enhances nearby Main nodes, for example by amplifying an effect or drawing another Main node in the same bounce. |
| **Echo** | Adds a trigger, condition, or repeated action to a nearby Main node. |
| **Modifier** | Changes the whole orb, regardless of grid position. Use these runes for extra bounces, different flight physics, or recovery. |

- **Direct links:** The eight surrounding cells are a Main node's immediate neighborhood. Ordinary Support and Echo runes can connect diagonally.
- **Relays and insulation:** A relay carries Support only from the three cells opposite the link toward its Main node. This applies to diagonal links too, and can chain through up to eight relays. A relay loop does not duplicate an effect. Insulator cells do not participate in links, but do not break an alternate route around them. Echoes do not travel through relays.
- **Multicast:** Double, Triple, and Quad Cast draw one, two, or three more nodes in grid order. Each multicast slot can extend the draw only once per bounce, and no Main node is drawn twice. Multicast runes determine draw count only. Each drawn node pays and executes separately, with its own linked amplifiers, Echoes, and Split effect. If a node cannot pay, the orb starts recovery; earlier casts are not undone.
- **Use Limit:** Each linked copy grants a node one use per throw, with separate counts for each node. A use is spent only on a successful cast. The orb skips exhausted nodes and keeps drawing in grid order; nodes not linked to Use Limit are unlimited.
- **Nested orbs:** Socket an orb with a strictly smaller grid to use it as a Main node. Launching it requires one spare bounce and, for a player-owned orb, room under that player's active-orb limit. Failed launches do not consume the extra bounce or the template.
- **Visual preview:** Hover a Support, Echo, or relay to see its paths toward Main nodes. Hover a Main rune or nested orb to see its incoming links. Slot-edge arrows mark relays even when nothing is hovered. Click **#** beside the grid to show or hide the Main and nested-orb order badges. The badges show the base grid order; multicast and Echo conditions can change what actually happens on a bounce.

Slot borders show rune schools, not stacking groups. Hovering a rune marks global conflicts in red; some effects, such as Split, instead compete locally for the same Main node.

## Find runes and try the new modifiers

There are **74 enabled runes**: 19 Main, 19 Support, 27 Modifier, and 9 Echo. The creative inventory uses a single **Echo Orb** tab. Its role and school buttons filter runes within the tab, and the search field also accepts item names. A carved glyph identifies the individual rune, the stone silhouette indicates its role, and the inlay color matches its school. The four orb variants have their own icons and layered flight models; impacts emit expanding echoes and the sound pitch varies with the orb and bounce count.

| Rune | Effect |
| --- | --- |
| **Speed Surge** | This Main rune costs 8 base durability and increases the orb's current speed by 10%. Power Amplify increases the bonus. Speed can exceed that of the previous bounce, but the general physics safety cap still applies. |
| **Echo Tether** | Throws the orb without consuming the held item. The individual orb remains locked while in flight, including against reprogramming and repair. Recovery updates the original item's durability and clears the lock without spawning another orb. Dispensers keep the same orb in their slot. |
| **First Echo Lock** | Steers toward the first entity hit without switching targets. If the target disappears, steering pauses; no other entity takes its place. Mutually exclusive with Homing; on existing grids with both runes, the last in grid order wins. |
| **Vein Sieve** | Only blocks in Forge's `forge:ores` tag can be destroyed by the orb. The restriction also applies to delayed Echo casts. |
| **Pack Rune** | Craft a Blank Rune with a Chest. While socketed, ordinary items can occupy the remaining backpack slots and stack up to their usual limits. Removing the rune stops new deposits but still allows withdrawals. Shulker boxes and other non-nestable items are excluded. Recover the orb to keep its contents when thrown. |

## Use Echoes to control execution

- **Echo: Bounce Counter** starts with a period of two effective bounces. Each extra adjacent copy lengthens the period by one. The attached Main can fire only on multiples of that period.
- **Echo: High-Speed Threshold** requires at least 1 block per tick, while **Echo: Low-Speed Threshold** requires strictly less than 1 block per tick. Both use the speed just before the current impact. A Main blocked by the counter or a speed threshold does not spend its durability.

## Budget durability and plan recovery

For each node, `k` counts its participating Main, Support, and Echo runes (not multicast). Above three participants, the ordinary cost is multiplied by `1 + 0.15 × (k − 3)^1.5`, then rounded.

Without a recovery rune, the orb is consumed. Choose **Drop**, **Return**, or **Teleport** to recover it and keep its unlaunched nested orbs, or **Tether** to keep the original orb locked in place until recovery. **None** discards unlaunched nested orbs. **Self-Destruct** consumes the host and its runes, but safely ejects non-rune cargo, including unlaunched nested orbs and other backpack items. It also exchanges each started 250 points of remaining durability for one amethyst shard, up to **four**. You can repair manually in an anvil for **250 durability per amethyst shard**, plus one experience level per shard used.

Normal chunk unload saves the flying orb in place, without triggering insurance. Eligible orbs use insurance on dimension transfer, player-linked unload, or void loss. Void recovery preserves the orb and cargo without firing Deathrattle. If Teleport cannot reach a same-dimension online owner and has no source block, it sends the orb and cargo to the owner's mailbox. On login, items that do not fit in the inventory stay in the mailbox instead of dropping.

## Work with blocks and fluids

- Player-owned block changes respect interaction permissions and Forge break/place events. Dispensers use a dedicated FakePlayer for those checks; set `[world] allowDispenserWorldModification = false` in the world's `echo_orb-server.toml` to prevent dispenser block breaking and placement. The default is `true`.
- **Sponge Absorb** removes pure water and aquatic plants and drains waterlogged blocks without destroying them or losing block data. It skips solid water-bearing blocks it cannot drain. **Obsidian Condense** turns lava sources into obsidian and flowing lava into cobblestone.
- **Fluid Phase (`PASS`)** ignores fluid collisions, drag, and current push from water and lava. Without entity piercing, an entity hit ends collision checks for the rest of that tick; the orb does not subsequently hit a wall on the same path.
- Power Amplify (+15% power), Area Expand (+10% radius), and Duration Extend (+15% time) add a percentage of the base value per copy, with no stacking caps. Fortune Amplify starts at Fortune I and grants one additional level per +100% power, up to Fortune III.
- **Echo Radar** scans a cone pointing along the incoming flight direction (8 blocks long at base, 70° total angle), highlighting creatures and outlining ores through walls.
- **Entity Counter Pulse** counts living entities within 6 blocks of the trigger (scaled by radius) and outputs their count as a signal from 0 to 15 for 20 ticks.
- **Duration Extend** applies to both Void Platform and Glimmer Beacon. When placed manually, they expire after 100 and 600 ticks respectively.

Twelve disabled rune item IDs remain registered solely for old-save compatibility: `material_sensor`, `mod_hitbox_up`, `mod_hitbox_down`, `support_dir_up`, `support_dir_down`, `support_dir_left`, `support_dir_right`, `support_overload_core`, `time_slow`, `excavate_3x3`, `healing_wave`, and `echo_cond_skip` (Echo: Conditional Skip). They have no gameplay effect, do not participate in grid links, and do not appear in recipes, loot, or the creative tab. The old `AlwaysCast` save key is ignored and no longer written. These IDs and the legacy key compatibility are slated for removal in the next major release. See [core mechanics](docs/core-mechanics.md) and [rune taxonomy](docs/rune-taxonomy.md).

## Build a redstone repair loop

1. Use a recoverable orb with a dispenser. **Redstone Signal Sampler** stores the latest signal strength at impact, including 0. **Redstone Pulse** reuses that strength at the impact surface for 4 game ticks (0.2 seconds at 20 TPS), with no output for a sample of 0. It defaults to 15 before the first sample, and only a new sample replaces the stored value. **Entity Counter Pulse** instead emits the number of nearby living entities (capped at 15) for 20 ticks.
2. Route recovered orbs to a **Repair Pedestal**. Hoppers above or at the sides can insert one orb and up to 64 amethyst shards into separate slots. There's no GUI: right-click with an orb or shards to insert; empty-hand right-click takes the orb first, then the stored shards.
3. Power the pedestal with redstone. Every 10 ticks while powered, it can spend one shard to restore up to **250 durability**. A comparator reads the floored durability fraction times 15, or 0 when the orb slot is empty.
4. Use a hopper under the pedestal to return the orb to the dispenser or to storage. The bottom hopper pulls **only fully repaired orbs**, never shards.

## Development

Build with Java 17 and the Gradle wrapper: `./gradlew build` (`gradlew.bat build` on Windows). After changing generated assets or data, regenerate them with `./gradlew runData`, then run the headless Forge acceptance tests with `./gradlew runGameTestServer`. The recipe tests use the resources loaded by the GameTest server. To check the client visuals, open a programmed 4×4 orb with a 2×2 relay loop and hover an amplifier, a relay, and a Main. Toggle **#** and verify that Main and nested-orb badges follow the grid's reading order.

## License

[MIT](LICENSE)
