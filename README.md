# Echo Orb (回声球)

Echo Orb turns throwable, bouncing orbs into programmable tools for **Minecraft 1.20.1 / Forge 47.x**. Use them to move items and entities, tend crops, work terrain, or control redstone. Runes do not deal direct damage.

## Program and throw an orb

Hold an orb and **sneak + right-click** to open its rune backpack. This is the only interface for programming runes and managing nested orbs; no workbench is needed. Right-click without sneaking to throw the orb, or load it into a dispenser.

Craft a Consumable or Apprentice Echo Orb to get started, or look for Resonant and Void Echo Orbs and advanced runes in structure chests. The four orb types have different starting grid sizes but share the same stock physics: **1,000 durability**, **one bounce**, **0.65 elasticity**, **0.045 gravity**, and **1.25 launch speed**. Install modifier runes to change the flight or recovery behavior.

## Read the spatial grid

| Rune role | What it does |
| --- | --- |
| **Main** | Performs a world action. Main nodes are read left to right, top to bottom, as the orb bounces. |
| **Support** | Enhances nearby Main nodes, for example by amplifying an effect or drawing another Main node in the same bounce. |
| **Echo** | Adds a trigger, condition, or repeated action to a nearby Main node. |
| **Modifier** | Changes the whole orb, regardless of grid position. Use these runes for extra bounces, different flight physics, or recovery. |

- **Direct links:** The eight surrounding cells are a Main node's immediate neighborhood. Ordinary Support and Echo runes can connect diagonally; a directional amplifier adds `+0.70` power only to the orthogonally adjacent Main node it points at.
- **Relays and insulation:** Relay runes carry ordinary Support effects across chains of adjacent relays, up to eight relay hops. A relay loop does not duplicate an effect. Insulator cells do not participate in links, but do not break an alternate route around them. Echoes and directional amplifiers do not travel through relays.
- **Multicast:** Double, Triple, and Quad Cast draw one, two, or three more nodes in grid order. An extra node can extend the chain with a different multicast rune. Each multicast slot contributes at most once per bounce, and no Main node is drawn twice.
- **Nested orbs:** Socket an orb with a strictly smaller grid to use it as a Main node. When that node fires, it launches the child orb if the parent has a bounce to spare.
- **Visual preview:** Hover a Support, Echo, or relay to see its paths toward Main nodes. Hover a Main rune or nested orb to see its incoming links. Slot-edge arrows show directional amplifiers and relays even when nothing is hovered. Click **#** beside the grid to show or hide the Main and nested-orb order badges. The badges show the base grid order; multicast and Echo conditions can change what actually happens on a bounce.

Slot borders show rune schools, not stacking groups. Hovering a rune marks global conflicts in red; some effects, such as Split, instead compete locally for the same Main node.

## Find runes and try the new modifiers

The creative inventory uses a single **Echo Orb** tab. Its role and school buttons filter runes within the tab, and the search field also accepts item names. A carved glyph identifies the individual rune, the stone silhouette indicates its role, and the inlay color matches its school. The four orb variants have their own icons and layered flight models; impacts emit expanding echoes and the sound pitch varies with the orb and bounce count.

| Rune | Effect |
| --- | --- |
| **Echo Tether** | Throws the orb without consuming the held item. The individual orb remains locked while in flight, including against reprogramming and repair. Recovery updates the original item's durability and clears the lock without spawning another orb. Dispensers keep the same orb in their slot. Split stacks before using it. |
| **First Echo Lock** | Steers toward the first entity hit without switching targets. If the target disappears, steering pauses; no other entity takes its place. Mutually exclusive with Homing; on existing grids with both runes, the last in grid order wins. |
| **Vein Sieve** | Only blocks in Forge's `forge:ores` tag can be destroyed by the orb. The restriction also applies to delayed Echo casts. |

## Use Echoes to control execution

- **Echo Counter** starts with a period of three effective bounces. Each extra adjacent copy lengthens the period by one. It allows the attached Main to fire only on multiples of that period.
- **Echo Threshold** requires a current speed of at least `1.0` block per tick. A node gated by the counter or speed threshold does not spend that Main rune's durability when skipped.
- **Echo Conditional Skip** advances the cursor one extra node after the current draw if the collision was with a fluid surface, the ball is below 25% durability, or the stored redstone sample is positive.

## Budget durability and plan recovery

A cast with up to three participating runes pays the ordinary adjusted cost. Beyond three, the ordinary portion is multiplied by `1 + 0.15 × (k − 3)^1.5`, where `k` is the number of participating Main, Support, and Echo runes. The game rounds the adjusted cost before adding fixed surcharges. **Overload Core** raises power and radius, allowing them to reach `4.0×` and `3.3×` respectively, but adds a fixed **100 durability** to a cast on a standard orb.

Without a recovery rune, the orb is consumed. Choose **Drop**, **Return**, or **Teleport** to recover it and keep its unlaunched nested orbs. **None** and **Self-Destruct** discard unlaunched nested orbs. Self-Destruct exchanges each started 250 points of remaining durability for one amethyst shard, up to **four**. You can repair manually in an anvil for **250 durability per amethyst shard**, plus one experience level per shard used.

## Build a redstone repair loop

1. Use a recoverable orb with a dispenser. **Redstone Pulse** generates a full-strength signal at the impact surface for 4 game ticks (0.2 seconds at 20 TPS). **Entity Counter Pulse** instead emits the number of nearby living entities (capped at 15) for 20 ticks. **Redstone Signal Sampler** stores nearby signal strength on the orb for later conditional skips.
2. Route recovered orbs to a **Repair Pedestal**. Hoppers above or at the sides can insert one orb and up to 64 amethyst shards into separate slots. There's no GUI: right-click with an orb or shards to insert; empty-hand right-click takes the orb first, then the stored shards.
3. Power the pedestal with redstone. Every 10 ticks while powered, it can spend one shard to restore up to **250 durability**. A comparator reads the floored durability fraction times 15, or 0 when the orb slot is empty.
4. Use a hopper under the pedestal to return the orb to the dispenser or to storage. The bottom hopper pulls **only fully repaired orbs**, never shards.

## Development

Build with Java 17 and the Gradle wrapper: `./gradlew build` (`gradlew.bat build` on Windows). Run the headless Forge acceptance tests with `./gradlew runGameTestServer`. To check the client visuals, open a programmed 4×4 orb with a 2×2 relay loop and hover an amplifier, a relay, and a Main. Toggle **#** and verify that Main and nested-orb badges follow the grid's reading order.

## License

[MIT](LICENSE)
