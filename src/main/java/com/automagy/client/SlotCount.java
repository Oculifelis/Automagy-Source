package com.automagy.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws a slot's count in the bottom right corner. One or two digits draw at full size like a vanilla stack; anything longer draws at half size so it never runs into the next slot. */
final class SlotCount {
    private SlotCount() {
    }

    static void draw(GuiGraphicsExtractor g, Font font, String s, int x, int y) {
        if (s.isEmpty()) {
            return;
        }
        int w = font.width(s);
        if (w <= 12) {
            g.text(font, s, x + 17 - w, y + 9, 0xFFFFFFFF, true);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x + 17, y + 16);
        g.pose().scale(0.5F, 0.5F);
        g.text(font, s, -w, -8, 0xFFFFFFFF, true);
        g.pose().popMatrix();
    }
}
