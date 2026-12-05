package com.automagy.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Draws a slot's count in the bottom right corner. One or two digits draw at full size like a vanilla stack; anything longer draws at half size so it never runs into the next slot. */
final class SlotCount {
    private SlotCount() {
    }

    static void draw(GuiGraphics g, Font font, String s, int x, int y) {
        if (s.isEmpty()) {
            return;
        }
        int w = font.width(s);
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 200.0F);
        if (w <= 12) {
            g.drawString(font, s, x + 17 - w, y + 9, 0xFFFFFFFF, true);
        } else {
            g.pose().translate(x + 17, y + 16, 0.0F);
            g.pose().scale(0.5F, 0.5F, 1.0F);
            g.drawString(font, s, -w, -8, 0xFFFFFFFF, true);
        }
        g.pose().popPose();
    }
}
