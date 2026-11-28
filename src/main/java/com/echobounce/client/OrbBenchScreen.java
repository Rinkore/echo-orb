package com.echobounce.client;

import com.echobounce.engine.GridTopologyAnalyzer;
import com.echobounce.engine.GridTopologyAnalyzer.Direction;
import com.echobounce.engine.GridTopologyAnalyzer.LinkEdge;
import com.echobounce.engine.GridTopologyAnalyzer.LinkType;
import com.echobounce.engine.GridTopologyAnalyzer.MainNode;
import com.echobounce.engine.GridTopologyAnalyzer.TopologyResult;
import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.item.RuneItem;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The portable rune grid shows the same topology the orb compiles on launch. */
public class OrbBenchScreen extends AbstractContainerScreen<OrbBenchMenu> {
    private static final int SLOT_SIZE = 16;
    private static final int CONFLICT_COLOR = 0xFFFF5555;
    private static final int LINK_HIGHLIGHT_COLOR = 0xFFE0F7FF;
    private static final String ORDER_PREVIEW_KEY = "gui.echo_orb.bench.order_preview.";

    private final Item[] gridItems;
    private TopologyResult topology;
    private Slot topologyHover;
    private final Set<LinkEdge> visibleEdges = new LinkedHashSet<>();
    private final Set<Integer> highlightedSlots = new LinkedHashSet<>();
    private boolean showOrderPreview;

    public OrbBenchScreen(OrbBenchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        int n = menu.getGridSize();
        this.gridItems = new Item[n * n];
        this.imageWidth = Math.max(184, n * 18 + 24);
        this.imageHeight = 20 + n * 18 + 18 + 82 + 12;
        this.titleLabelX = 10;
        this.titleLabelY = 6;
        this.inventoryLabelX = (this.imageWidth - 162) / 2;
        this.inventoryLabelY = 20 + n * 18 + 6;
    }

    @Override
    protected void init() {
        super.init();
        Slot rightmost = menu.slots.get(menu.getGridSize() - 1);
        Button orderButton = Button.builder(Component.literal("#"), button -> {
                    showOrderPreview = !showOrderPreview;
                    updateOrderButton(button);
                })
                .bounds(leftPos + rightmost.x + SLOT_SIZE + 6, topPos + rightmost.y - 1, 20, 18)
                .createNarration(ignored -> orderPreviewText())
                .build();
        updateOrderButton(orderButton);
        addRenderableWidget(orderButton);
    }

    private MutableComponent orderPreviewText() {
        return Component.translatable(ORDER_PREVIEW_KEY + (showOrderPreview ? "on" : "off"));
    }

    private void updateOrderButton(Button button) {
        button.setMessage(Component.literal(showOrderPreview ? "1…" : "#"));
        button.setFGColor(showOrderPreview ? 0xFF90EEFF : 0xFFE2E8F0);
        button.setTooltip(Tooltip.create(orderPreviewText()));
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        refreshTopology();
        renderBackground(gfx);
        super.render(gfx, mouseX, mouseY, partialTick);
        renderTooltip(gfx, mouseX, mouseY);
    }

    private void refreshTopology() {
        // Read synchronized menu slots, not the held item's potentially stale NBT. For
        // topology only the rune ID and presence of a nested orb matter.
        boolean changed = topology == null;
        for (int i = 0; i < gridItems.length; i++) {
            Item item = menu.slots.get(i).getItem().getItem();
            if (gridItems[i] != item) {
                gridItems[i] = item;
                changed = true;
            }
        }
        if (changed) {
            List<String> runeIds = new ArrayList<>(gridItems.length);
            for (Item item : gridItems) {
                runeIds.add(item instanceof RuneItem rune ? rune.getDefinition().id() : "");
            }
            topology = GridTopologyAnalyzer.analyze(menu.getGridSize(), runeIds,
                    slot -> gridItems[slot] instanceof EchoBounceOrbItem);
            topologyHover = null;
            visibleEdges.clear();
            highlightedSlots.clear();
        }
    }

    private void refreshHoveredLinks() {
        // Vanilla sets hoveredSlot during super.render(), immediately before renderLabels().
        Slot hovered = hoveredSlot != null && hoveredSlot.index < gridItems.length ? hoveredSlot : null;
        if (hovered == topologyHover) return;
        topologyHover = hovered;
        visibleEdges.clear();
        highlightedSlots.clear();
        if (hovered == null) return;

        for (MainNode node : topology.nodes()) {
            Set<Integer> sources = new LinkedHashSet<>();
            if (node.slotIndex() == hovered.index) {
                // Start from the accepted effects so an unused relay branch isn't shown
                // as powering the hovered main.
                for (LinkEdge edge : node.edges()) {
                    if (edge.type() != LinkType.RELAY) sources.add(edge.fromSlot());
                }
            } else {
                sources.add(hovered.index);
            }
            // Trace each main's tree separately so routes from different mains don't mix.
            addForwardLinks(node.edges(), sources);
        }
        for (LinkEdge edge : visibleEdges) {
            highlightedSlots.add(edge.fromSlot());
            highlightedSlots.add(edge.toSlot());
        }
        highlightedSlots.remove(hovered.index);
    }

    private void addForwardLinks(List<LinkEdge> edges, Set<Integer> reachable) {
        boolean expanded;
        do {
            expanded = false;
            for (LinkEdge edge : edges) {
                if (reachable.contains(edge.fromSlot())) {
                    visibleEdges.add(edge);
                    expanded |= reachable.add(edge.toSlot());
                }
            }
        } while (expanded);
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        gfx.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF161923);
        gfx.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF4C566A);

        for (Slot slot : menu.slots) {
            if (!slot.isActive()) continue;
            int sx = leftPos + slot.x - 1;
            int sy = topPos + slot.y - 1;
            int borderColor = 0xFF3B4252;
            Item item = slot.getItem().getItem();
            if (item instanceof RuneItem rune) {
                borderColor = rune.getDefinition().subcategory().getArgbColor();
            } else if (item instanceof EchoBounceOrbItem) {
                borderColor = RuneCategory.MAIN.getArgbColor();
            }
            gfx.fill(sx, sy, sx + 18, sy + 18, 0xFF0F111A);
            gfx.renderOutline(sx, sy, 18, 18, borderColor);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        String gridTitle = title.getString() + " (" + menu.getGridSize() + "x" + menu.getGridSize() + ")";
        gfx.drawString(font, gridTitle, titleLabelX, titleLabelY, 0xFFE2E8F0, false);
        gfx.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF94A3B8, false);

        String legend = Component.translatable("gui.echo_orb.bench.legend").getString();
        gfx.drawString(font, legend, (imageWidth - font.width(legend)) / 2,
                imageHeight - 10, 0xFF94A3B8, false);

        refreshHoveredLinks();
        // 1.20.1's renderSlot is private. This foreground pass is directly after
        // slot rendering, with the same panel-local coordinates, below carried items/tooltips.
        gfx.pose().pushPose();
        gfx.pose().translate(0, 0, 220);
        for (LinkEdge edge : visibleEdges) renderLink(gfx, edge);
        renderSlotOverlays(gfx);
        if (showOrderPreview) {
            int order = 1;
            for (MainNode node : topology.nodes()) {
                renderOrderBadge(gfx, menu.slots.get(node.slotIndex()), order++);
            }
        }
        gfx.pose().popPose();
    }

    private void renderLink(GuiGraphics gfx, LinkEdge edge) {
        Slot from = menu.slots.get(edge.fromSlot());
        Slot to = menu.slots.get(edge.toSlot());
        int dx = to.x - from.x;
        int dy = to.y - from.y;
        int color = switch (edge.type()) {
            case SUPPORT -> 0xA084F5C4;
            case ECHO -> 0xA0E4AFFF;
            case DIRECTIONAL -> 0xB0FFE08E;
            case RELAY -> 0xA080D5FF;
        };
        // A thin, translucent strip connects actual slots without obscuring their icons.
        gfx.pose().pushPose();
        gfx.pose().translate(from.x + SLOT_SIZE / 2f, from.y + SLOT_SIZE / 2f, 0);
        gfx.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        int length = (int) Math.round(Math.hypot(dx, dy));
        gfx.fill(0, -1, length, 2, (color & 0x00FFFFFF) | 0x30000000);
        gfx.fill(0, 0, length, 1, color);
        gfx.pose().popPose();
    }

    private void renderSlotOverlays(GuiGraphics gfx) {
        RuneDefinition hoveredRune = topologyHover != null && gridItems[topologyHover.index] instanceof RuneItem rune
                ? rune.getDefinition() : null;
        for (int i = 0; i < gridItems.length; i++) {
            Slot slot = menu.slots.get(i);
            boolean conflict = hoveredRune != null && slot != topologyHover && gridItems[i] instanceof RuneItem rune
                    && hoveredRune.conflictsGloballyWith(rune.getDefinition());
            if (conflict || highlightedSlots.contains(i)) {
                gfx.renderOutline(slot.x - 1, slot.y - 1, 18, 18,
                        conflict ? CONFLICT_COLOR : LINK_HIGHLIGHT_COLOR);
            }
            if (gridItems[i] instanceof RuneItem rune) {
                String id = rune.getDefinition().id();
                Direction direction = GridTopologyAnalyzer.direction(id);
                if (direction != null) {
                    renderEdgeArrow(gfx, slot, direction, 0xF0FFE08E);
                } else if (id.equals("support_relay")) {
                    // A relay is omnidirectional: mark all four sides, not a fixed output.
                    renderEdgeArrow(gfx, slot, Direction.UP, 0xD090DFFF);
                    renderEdgeArrow(gfx, slot, Direction.DOWN, 0xD090DFFF);
                    renderEdgeArrow(gfx, slot, Direction.LEFT, 0xD090DFFF);
                    renderEdgeArrow(gfx, slot, Direction.RIGHT, 0xD090DFFF);
                }
            }
        }
    }

    private static void renderEdgeArrow(GuiGraphics gfx, Slot slot, Direction direction, int color) {
        int dx = direction.colOffset();
        int dy = direction.rowOffset();
        int x = slot.x + SLOT_SIZE / 2 + 7 * dx;
        int y = slot.y + SLOT_SIZE / 2 + 7 * dy;
        int glow = (color & 0x00FFFFFF) | 0x50000000;
        gfx.fill(x - 1, y - 1, x + 2, y + 2, glow);
        pixel(gfx, x, y, color);
        pixel(gfx, x - dx - dy, y - dy + dx, color);
        pixel(gfx, x - dx + dy, y - dy - dx, color);
    }

    private static void pixel(GuiGraphics gfx, int x, int y, int color) {
        gfx.fill(x, y, x + 1, y + 1, color);
    }

    private void renderOrderBadge(GuiGraphics gfx, Slot slot, int order) {
        String label = Integer.toString(order);
        gfx.pose().pushPose();
        gfx.pose().translate(slot.x, slot.y, 0);
        gfx.pose().scale(0.75f, 0.75f, 1);
        gfx.fill(0, 0, font.width(label) + 2, font.lineHeight, 0xE0161930);
        gfx.drawString(font, label, 1, 0, 0xFFE2F7FF, false);
        gfx.pose().popPose();
    }
}
