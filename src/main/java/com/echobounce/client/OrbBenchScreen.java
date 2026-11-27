package com.echobounce.client;

import com.echobounce.item.EchoBounceOrbItem;
import com.echobounce.item.RuneItem;
import com.echobounce.menu.OrbBenchMenu;
import com.echobounce.rune.RuneCategory;
import com.echobounce.rune.RuneDefinition;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * N x N Backpack-style GUI screen for Echo Orb programming.
 * Highlights 3x3 adjacency synergies when hovering over MAIN, SUPPORT, or ECHO runes.
 */
public class OrbBenchScreen extends AbstractContainerScreen<OrbBenchMenu> {

    public OrbBenchScreen(OrbBenchMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        int n = menu.getGridSize();
        this.imageWidth = Math.max(184, n * 18 + 24);
        this.imageHeight = 20 + n * 18 + 18 + 82 + 12;
        this.titleLabelX = 10;
        this.titleLabelY = 6;
        this.inventoryLabelX = (this.imageWidth - 162) / 2;
        this.inventoryLabelY = 20 + n * 18 + 6;
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        int n = menu.getGridSize();

        gfx.fill(x, y, x + imageWidth, y + imageHeight, 0xFF161923);
        gfx.renderOutline(x, y, imageWidth, imageHeight, 0xFF4C566A);

        int hoveredRow = -1;
        int hoveredCol = -1;
        RuneCategory hoveredCat = null;
        RuneDefinition hoveredDef = null;
        if (hoveredSlot != null && hoveredSlot.index < n * n) {
            ItemStack hoveredStack = hoveredSlot.getItem();
            if (hoveredStack.getItem() instanceof RuneItem ri) {
                hoveredRow = hoveredSlot.index / n;
                hoveredCol = hoveredSlot.index % n;
                hoveredCat = ri.getDefinition().category();
                hoveredDef = ri.getDefinition();
            } else if (hoveredStack.getItem() instanceof EchoBounceOrbItem) {
                hoveredRow = hoveredSlot.index / n;
                hoveredCol = hoveredSlot.index % n;
                hoveredCat = RuneCategory.MAIN;
            }
        }

        for (Slot slot : menu.slots) {
            if (!slot.isActive()) continue;
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            int borderColor = 0xFF3B4252;
            ItemStack item = slot.getItem();
            if (item.getItem() instanceof RuneItem runeItem) {
                // School color gives a finer visual read than the broad role color.
                borderColor = runeItem.getDefinition().subcategory().getArgbColor();
            } else if (item.getItem() instanceof EchoBounceOrbItem) {
                borderColor = RuneCategory.MAIN.getArgbColor();
            }

            // Same-name and global exclusive groups are real conflicts; mark them red.
            // SPLIT conflicts are local to a MAIN rune's neighborhood and are explained in the tooltip.
            boolean conflict = false;
            if (hoveredDef != null && slot != hoveredSlot && slot.index < n * n
                    && item.getItem() instanceof RuneItem otherRune) {
                conflict = hoveredDef.conflictsGloballyWith(otherRune.getDefinition());
            }

            // Highlight 3x3 neighbor synergy for MAIN <-> SUPPORT/ECHO
            if (hoveredCat != null && hoveredCat != RuneCategory.MODIFIER && slot.index < n * n && slot != hoveredSlot) {
                int r = slot.index / n;
                int c = slot.index % n;
                if (Math.abs(r - hoveredRow) <= 1 && Math.abs(c - hoveredCol) <= 1) {
                    borderColor = 0xFFFFFFFF;
                }
            }
            if (conflict) {
                borderColor = 0xFFFF5555;
            }

            gfx.fill(sx, sy, sx + 18, sy + 18, 0xFF0F111A);
            gfx.renderOutline(sx, sy, 18, 18, borderColor);
        }
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        renderBackground(gfx);
        super.render(gfx, mouseX, mouseY, partialTick);
        renderTooltip(gfx, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        String gridTitle = this.title.getString() + " (" + menu.getGridSize() + "x" + menu.getGridSize() + ")";
        gfx.drawString(this.font, gridTitle, this.titleLabelX, this.titleLabelY, 0xFFE2E8F0, false);
        gfx.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xFF94A3B8, false);

        String legend = Component.translatable("gui.echo_orb.bench.legend").getString();
        gfx.drawString(this.font, legend, (this.imageWidth - this.font.width(legend)) / 2,
                this.imageHeight - 10, 0xFF94A3B8, false);
    }
}
