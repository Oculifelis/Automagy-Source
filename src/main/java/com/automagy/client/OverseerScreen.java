package com.automagy.client;

import com.automagy.golem.OverseerMenu;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/** The overseer's three focus slots and a vis tube filled to its range against the cap. */
public class OverseerScreen extends AbstractContainerScreen<OverseerMenu> {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath("automagia", "textures/gui/overseer.png");
    private static final int TEXT = 0xFFE8D9B0;
    private static final int TEXT_Y = 67;
    /** The whole tube, and the fill inside it. */
    private static final int BAR_X = 12, BAR_Y = 45, BAR_W = 152, BAR_H = 19;
    private static final int FILL_X = 24, FILL_Y = 48, FILL_W = 128, FILL_H = 13;
    /** The bright front of the fill: its width, and how much of it lies behind the end of the fill. */
    private static final int TIP_W = 18, TIP_BACK = 9;
    private static final int FILL_V = 172, TIP_V = 224, GLASS_V = 237;
    private static final int FRAMES = 8, FRAME_MS = 110;

    public OverseerScreen(OverseerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 170;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float a) {
        super.render(graphics, mouseX, mouseY, a);
        renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float a, int mouseX, int mouseY) {
        graphics.blit(BACKGROUND, leftPos, topPos, 0.0F, 0.0F, imageWidth, imageHeight, 256, 256);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int n = fill();
        if (n > 0) {
            int frame = (int) (Util.getMillis() / FRAME_MS % FRAMES);
            sprite(graphics, FILL_X, FILL_Y, frame % 2 * FILL_W, FILL_V + frame / 2 * FILL_H, n, FILL_H);
            int from = Math.max(0, TIP_BACK - n), to = Math.min(TIP_W, TIP_BACK + FILL_W - n);
            sprite(graphics, FILL_X + n - TIP_BACK + from, FILL_Y, frame * TIP_W + from, TIP_V, to - from, FILL_H);
        }
        sprite(graphics, BAR_X, BAR_Y, 0, GLASS_V, BAR_W, BAR_H);
        RenderSystem.disableBlend();
    }

    /** How much of the tube is filled, in pixels: the range over the cap; any range at all shows. */
    private int fill() {
        int range = menu.range();
        return range <= 0 ? 0 : Math.clamp((long) FILL_W * range / menu.cap(), 1, FILL_W);
    }

    private void sprite(GuiGraphics graphics, int x, int y, int u, int v, int w, int h) {
        graphics.blit(BACKGROUND, leftPos + x, topPos + y, u, v, w, h, 256, 256);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, 8, 6, TEXT, false);
        Component range = Component.translatable("automagia.overseer.range", menu.range(), menu.cap());
        graphics.drawString(font, range, (imageWidth - font.width(range)) / 2, TEXT_Y, TEXT, false);
    }
}
