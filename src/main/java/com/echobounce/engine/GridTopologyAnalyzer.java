package com.echobounce.engine;

import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;
import com.echobounce.rune.RuneStackGroup;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

/** The same row-major compiler is used by flight and the portable editor. */
public final class GridTopologyAnalyzer {
    public static final int MAX_RELAY_HOPS = 8;
    // Clockwise from north; the opposite direction and its immediate neighbors conduct.
    private static final int[] ROW_OFFSETS = {-1, -1, 0, 1, 1, 1, 0, -1};
    private static final int[] COL_OFFSETS = {0, 1, 1, 1, 0, -1, -1, -1};

    public enum LinkType { SUPPORT, ECHO, RELAY }
    public record LinkEdge(int fromSlot, int toSlot, LinkType type) {}
    public record MainNode(int slotIndex, String id, boolean nested, List<String> supports,
                           List<String> echoes, List<LinkEdge> edges, Map<Integer, List<LinkEdge>> hoverLinks) {
        /** Actual routes for a hover, without joining unrelated directions at a shared relay. */
        public List<LinkEdge> linksFrom(int hoveredSlot) {
            return hoverLinks.getOrDefault(hoveredSlot, List.of());
        }
    }
    public record TopologyResult(List<MainNode> nodes, List<LinkEdge> edges) {}
    private record Source(int slot, String id, LinkEdge edge, Relay route) {}
    private record Relay(int slot, int depth, int towardMain, LinkEdge edge, Relay next) {
        boolean contains(int candidate) {
            for (Relay step = this; step != null; step = step.next()) {
                if (step.slot() == candidate) return true;
            }
            return false;
        }
    }

    private GridTopologyAnalyzer() {}

    public static TopologyResult analyze(int size, List<String> runeIds, IntPredicate nestedAt) {
        List<MainNode> nodes = new ArrayList<>();
        Set<LinkEdge> edges = new LinkedHashSet<>();
        int count = size * size;
        List<String> grid = new ArrayList<>(count);
        boolean[] nested = new boolean[count];
        for (int i = 0; i < count; i++) {
            nested[i] = nestedAt.test(i);
            String id = i < runeIds.size() ? runeIds.get(i) : "";
            grid.add(nested[i] || !RuneRegistry.isEnabled(id) ? "" : id);
        }
        for (int i = 0; i < count; i++) {
            RuneDefinition definition = RuneRegistry.get(grid.get(i));
            if (!nested[i] && (definition == null || definition.category() != RuneCategory.MAIN)) continue;
            MainNode node = collect(size, grid, i, nested[i]);
            nodes.add(node);
            edges.addAll(node.edges());
        }
        return new TopologyResult(List.copyOf(nodes), List.copyOf(edges));
    }

    private static MainNode collect(int size, List<String> grid, int main, boolean nested) {
        List<Source> supports = new ArrayList<>();
        List<Source> echoes = new ArrayList<>();
        ArrayDeque<Relay> queue = new ArrayDeque<>();
        boolean[] seenSources = new boolean[grid.size()];
        Map<Integer, Relay> reachableRelays = new HashMap<>();
        Set<LinkEdge> relayEdges = new LinkedHashSet<>();
        scan(size, grid, main, null, seenSources, queue, supports, echoes);
        while (!queue.isEmpty()) {
            Relay relay = queue.removeFirst();
            reachableRelays.putIfAbsent(relay.slot(), relay);
            relayEdges.add(relay.edge());
            scan(size, grid, relay.slot(), relay, seenSources, queue, supports, echoes);
        }

        // Relay traversal order is not slot order. Resolve the split group only after collecting all paths.
        supports.stream().filter(GridTopologyAnalyzer::isSplit).max(Comparator.comparingInt(Source::slot))
                .ifPresent(winner -> supports.removeIf(source -> source != winner && isSplit(source)));

        Set<LinkEdge> edges = new LinkedHashSet<>();
        Map<Integer, Set<LinkEdge>> hover = new HashMap<>();
        for (Source source : supports) addSourceLinks(main, source, edges, hover);
        for (Source source : echoes) addSourceLinks(main, source, edges, hover);
        // An unused but reachable relay still shows a valid route of its own when hovered.
        reachableRelays.forEach((slot, relay) -> {
            if (!hover.containsKey(slot)) addRelayLinks(relay, linksAt(hover, slot));
        });
        edges.addAll(relayEdges);
        Map<Integer, List<LinkEdge>> hoverLinks = new HashMap<>();
        hover.forEach((slot, links) -> hoverLinks.put(slot, List.copyOf(links)));
        return new MainNode(main, grid.get(main), nested, supports.stream().map(Source::id).toList(),
                echoes.stream().map(Source::id).toList(), List.copyOf(edges), Map.copyOf(hoverLinks));
    }

    private static void scan(int size, List<String> grid, int target, Relay route, boolean[] seenSources,
                             ArrayDeque<Relay> queue, List<Source> supports, List<Source> echoes) {
        int row = target / size;
        int col = target % size;
        int depth = route == null ? 0 : route.depth();
        // Preserve row-major order within a BFS level, including direct links.
        for (int r = Math.max(0, row - 1); r <= Math.min(size - 1, row + 1); r++) {
            for (int c = Math.max(0, col - 1); c <= Math.min(size - 1, col + 1); c++) {
                if (r == row && c == col) continue;
                int direction = directionOf(r - row, c - col);
                if (route != null) {
                    int offset = (direction - route.towardMain() + 8) % 8;
                    if (offset < 3 || offset > 5) continue;
                }
                int from = r * size + c;
                String id = grid.get(from);
                RuneDefinition def = RuneRegistry.get(id);
                if (def == null || "support_insulator".equals(id)) continue;
                if ("support_relay".equals(id)) {
                    if (depth == MAX_RELAY_HOPS || (route != null && route.contains(from))) continue;
                    // The same relay can be approached from a different direction, or along a path
                    // with different visited slots. Neither case can be pruned by a global visited set.
                    queue.addLast(new Relay(from, depth + 1, (direction + 4) % 8,
                            new LinkEdge(from, target, LinkType.RELAY), route));
                    continue;
                }
                if (seenSources[from]) continue;
                LinkType type;
                if (def.category() == RuneCategory.SUPPORT) {
                    type = LinkType.SUPPORT;
                } else if (depth == 0 && def.category() == RuneCategory.ECHO) {
                    type = LinkType.ECHO;
                } else {
                    continue;
                }
                seenSources[from] = true;
                addWithStackRule(type == LinkType.ECHO ? echoes : supports,
                        new Source(from, id, new LinkEdge(from, target, type), route), def);
            }
        }
    }

    private static int directionOf(int row, int col) {
        for (int i = 0; i < 8; i++) {
            if (ROW_OFFSETS[i] == row && COL_OFFSETS[i] == col) return i;
        }
        throw new IllegalArgumentException("Not a neighboring offset: " + row + "," + col);
    }

    private static void addSourceLinks(int main, Source source, Set<LinkEdge> edges,
                                       Map<Integer, Set<LinkEdge>> hover) {
        edges.add(source.edge()); // Exactly one effect edge per source, regardless of alternate routes.
        Set<LinkEdge> sourceLinks = linksAt(hover, source.slot());
        sourceLinks.add(source.edge());
        addRelayLinks(source.route(), sourceLinks);
        linksAt(hover, main).addAll(sourceLinks);
        for (Relay relay = source.route(); relay != null; relay = relay.next()) {
            addRelayLinks(relay, linksAt(hover, relay.slot()));
        }
    }

    private static Set<LinkEdge> linksAt(Map<Integer, Set<LinkEdge>> hover, int slot) {
        return hover.computeIfAbsent(slot, key -> new LinkedHashSet<>());
    }

    private static void addRelayLinks(Relay route, Set<LinkEdge> links) {
        for (Relay step = route; step != null; step = step.next()) links.add(step.edge());
    }

    private static boolean isSplit(Source source) {
        return RuneRegistry.get(source.id()).stackGroup() == RuneStackGroup.SPLIT;
    }

    private static void addWithStackRule(List<Source> sources, Source candidate, RuneDefinition def) {
        if (def.stackGroup() == RuneStackGroup.SPLIT) {
            sources.add(candidate);
            return;
        }
        switch (def.stackRule()) {
            case UNIQUE_BY_NAME -> {
                if (sources.stream().anyMatch(source -> source.id().equals(candidate.id()))) return;
            }
            case UNIQUE_BY_TYPE -> sources.removeIf(source ->
                    RuneRegistry.get(source.id()).stackGroup() == def.stackGroup());
            case STACKABLE -> { }
        }
        sources.add(candidate);
    }
}
