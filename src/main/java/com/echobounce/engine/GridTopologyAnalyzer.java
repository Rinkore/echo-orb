package com.echobounce.engine;

import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.echobounce.rune.RuneRegistry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

/** The same row-major compiler is used by flight and the portable editor. */
public final class GridTopologyAnalyzer {
    public static final int MAX_RELAY_HOPS = 8;

    public enum Direction {
        UP(-1, 0), DOWN(1, 0), LEFT(0, -1), RIGHT(0, 1);
        private final int rowOffset;
        private final int colOffset;
        Direction(int rowOffset, int colOffset) {
            this.rowOffset = rowOffset;
            this.colOffset = colOffset;
        }
        public int rowOffset() { return rowOffset; }
        public int colOffset() { return colOffset; }
    }

    public enum LinkType { SUPPORT, ECHO, DIRECTIONAL, RELAY }
    public record LinkEdge(int fromSlot, int toSlot, LinkType type) {}
    public record MainNode(int slotIndex, String id, boolean nested, List<String> supports,
                           List<String> echoes, List<LinkEdge> edges) {}
    public record TopologyResult(List<MainNode> nodes, List<LinkEdge> edges) {}
    private record Source(int slot, String id, LinkEdge edge) {}
    private record Relay(int slot, int depth) {}

    private GridTopologyAnalyzer() {}

    public static Direction direction(String id) {
        return switch (id) {
            case "support_dir_up" -> Direction.UP;
            case "support_dir_down" -> Direction.DOWN;
            case "support_dir_left" -> Direction.LEFT;
            case "support_dir_right" -> Direction.RIGHT;
            default -> null;
        };
    }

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
        final int count = grid.size();
        List<Source> supports = new ArrayList<>();
        List<Source> echoes = new ArrayList<>();
        ArrayDeque<Relay> queue = new ArrayDeque<>();
        boolean[] visited = new boolean[count];
        LinkEdge[] relayEdges = new LinkEdge[count];
        visited[main] = true;
        scan(size, grid, main, 0, visited, relayEdges, queue, supports, echoes);
        while (!queue.isEmpty()) {
            Relay relay = queue.removeFirst();
            scan(size, grid, relay.slot(), relay.depth(), visited, relayEdges, queue, supports, echoes);
        }

        // Include only paths leading to accepted sources, plus reachable relay links for relay hover.
        Set<LinkEdge> edges = new LinkedHashSet<>();
        for (Source source : supports) edges.add(source.edge());
        for (Source source : echoes) edges.add(source.edge());
        for (LinkEdge edge : relayEdges) if (edge != null) edges.add(edge);
        return new MainNode(main, grid.get(main), nested, supports.stream().map(Source::id).toList(),
                echoes.stream().map(Source::id).toList(), List.copyOf(edges));
    }

    private static void scan(int size, List<String> grid, int target, int depth, boolean[] visited,
                             LinkEdge[] relayEdges, ArrayDeque<Relay> queue,
                             List<Source> supports, List<Source> echoes) {
        int row = target / size;
        int col = target % size;
        for (int r = Math.max(0, row - 1); r <= Math.min(size - 1, row + 1); r++) {
            for (int c = Math.max(0, col - 1); c <= Math.min(size - 1, col + 1); c++) {
                int from = r * size + c;
                if (visited[from]) continue;
                String id = grid.get(from);
                RuneDefinition def = RuneRegistry.get(id);
                if (def == null || "support_insulator".equals(id)) continue;
                if ("support_relay".equals(id)) {
                    if (depth == MAX_RELAY_HOPS) continue;
                    visited[from] = true;
                    relayEdges[from] = new LinkEdge(from, target, LinkType.RELAY);
                    queue.addLast(new Relay(from, depth + 1));
                    continue;
                }
                Direction dir = direction(id);
                LinkType type;
                if (dir != null) {
                    if (depth != 0 || r + dir.rowOffset() != row || c + dir.colOffset() != col) continue;
                    type = LinkType.DIRECTIONAL;
                } else if (def.category() == RuneCategory.SUPPORT) {
                    type = LinkType.SUPPORT;
                } else if (depth == 0 && def.category() == RuneCategory.ECHO) {
                    type = LinkType.ECHO;
                } else {
                    continue;
                }
                visited[from] = true;
                addWithStackRule(type == LinkType.ECHO ? echoes : supports,
                        new Source(from, id, new LinkEdge(from, target, type)), def);
            }
        }
    }

    private static void addWithStackRule(List<Source> sources, Source candidate, RuneDefinition def) {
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
