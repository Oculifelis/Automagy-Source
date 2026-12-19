package com.automagy.client;

import com.automagy.archive.ArchiveMenu;
import com.automagy.archive.GreaterRequisitionTomeBlockEntity;
import com.automagy.archive.GreaterTomeMenu;
import com.automagy.archive.TomeLineAction;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The greater requisition tome's desk: the Inventarium on the left with the amount, order and stock buttons; on the
 * right a parchment with three tabs (orders, stock lines, what is missing). Right-click a line to cancel it.
 */
public class GreaterTomeScreen extends AbstractContainerScreen<GreaterTomeMenu> {
    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("automagia", "textures/gui/greater_requisition_tome.png");
    private static final ResourceLocation BARS = ResourceLocation.fromNamespaceAndPath("automagia", "textures/gui/greater_requisition_tome_bars.png");
    private static final int TW = 512, TH = 256;
    private static final int PAGE = GreaterTomeMenu.COLUMNS * GreaterTomeMenu.ROWS;
    static final int GRID_X = 8, GRID_Y = 38;
    /** The amount row: minus, the field (part of the background), plus, order and stock. All of it is BTN_H tall. */
    static final int MINUS_X = 65, FIELD_X = 78, FIELD_W = 35, PLUS_X = 114, CHECK_X = 131, LOCK_X = 152;
    static final int BTN_Y = 128, BTN_H = 16, STEP_W = 12, BIG_W = 16;
    static final int SMALL_MINUS_X = 286, SMALL_PLUS_X = 318, SMALL_DY = 2, SMALL = 9;
    static final int RX = 190, RIGHT_EDGE = 328, ROW_Y = 26, ROW_H = 26, ROWS_SHOWN = 7;
    static final int MISS_Y = 38, MISS_H = 20, MISS_SHOWN = 8, NAME_EDGE = 260, FOOT_Y = 214;
    static final int TAB_X = 188, TAB_STEP = 48, TAB_W = 46;
    private static final int LIGHT = 0xFFE8D9B0, INK = 0xFF3B2A1A, RED = 0xFFA01810, GREEN = 0xFF2F6A1E, FAINT = 0xFF7A6448;

    /** Button sprites: a row per state (normal, hover, pressed), then the small ones with a column per state. */
    private static final int BTN_U = 340, BTN_V = 80, SMALL_U = 340, SMALL_V = 148;
    private static final int MINUS_U = BTN_U, PLUS_U = BTN_U + 12, CHECK_U = BTN_U + 24, OPEN_U = BTN_U + 40, SHUT_U = BTN_U + 56;
    /** Bars and small buttons are drawn with a margin of this many pixels for their shadow. */
    private static final int PAD = 2;
    private static final int SMALL_CELL = SMALL + PAD * 2;

    /** The braid bar on the bar texture: the full bar's frames, the empty bar, its end gems, and the piece round the spark. */
    private static final int BAR_X = 210, BAR_DY = 13, BAR_W = 118 + PAD * 2, BAR_H = 11 + PAD * 2, BAR_TEX = 512;
    private static final int FILL_X = 9 + PAD, FILL_W = 100, FRAMES = 8, FRAME_MS = 110;
    private static final int EMPTY_V = 30, TIP_V = 45, TIP_W = 12, TIP_BACK = 5, TIP_COLS = 33;
    private static final int GEM_U = 124, GEM_LEFT = 5, GEM_RIGHT = 114, GEM_DY = 5, GEM_W = 3, GEM_H = 5;
    private static final int GEM_OFF = 0, GEM_LOW = 1, GEM_MET = 2;

    /** The button held down with the mouse: one of these, or HELD_LINE + stock line * 2 + (1 for plus). */
    private static final int HELD_NONE = 0, HELD_MINUS = 1, HELD_PLUS = 2, HELD_CHECK = 3, HELD_LOCK = 4, HELD_LINE = 5;

    private int tab;
    private final int[] scroll = new int[3];
    private int gridScroll;
    private boolean shift, ctrl;
    private int held = HELD_NONE;

    public GreaterTomeScreen(GreaterTomeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 336;
        imageHeight = 242;
        titleLabelX = 8;
        titleLabelY = 26;
        inventoryLabelX = 8;
        inventoryLabelY = 148;
    }

    private GreaterRequisitionTomeBlockEntity tome() {
        return minecraft.level != null && minecraft.level.getBlockEntity(menu.pos()) instanceof GreaterRequisitionTomeBlockEntity t ? t : null;
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int lines() {
        GreaterRequisitionTomeBlockEntity t = tome();
        if (t == null) {
            return 0;
        }
        return switch (tab) {
            case 0 -> t.orders().size();
            case 1 -> t.stock().size();
            default -> t.missing().size();
        };
    }

    private int shown() {
        return tab == 2 ? MISS_SHOWN : ROWS_SHOWN;
    }

    /** The line under the mouse on the right, or -1. */
    private int lineAt(double mx, double my) {
        double x = mx - leftPos, y = my - topPos;
        int top = tab == 2 ? MISS_Y : ROW_Y, h = tab == 2 ? MISS_H : ROW_H;
        if (x < RX - 2 || x >= RIGHT_EDGE + 2 || y < top || y >= top + h * shown()) {
            return -1;
        }
        int i = scroll[tab] + (int) ((y - top) / h);
        return i < lines() ? i : -1;
    }

    private int gridAt(double mx, double my) {
        int col = (int) Math.floor((mx - leftPos - GRID_X) / 18);
        int row = (int) Math.floor((my - topPos - GRID_Y) / 18);
        if (col < 0 || col >= GreaterTomeMenu.COLUMNS || row < 0 || row >= GreaterTomeMenu.ROWS) {
            return -2;
        }
        int i = (gridScroll + row) * GreaterTomeMenu.COLUMNS + col;
        return i < menu.all().size() ? i : -1;
    }

    private void send(int id) {
        if (menu.clickMenuButton(minecraft.player, id)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private boolean stocked(ItemStack item) {
        GreaterRequisitionTomeBlockEntity t = tome();
        if (t == null || item.isEmpty()) {
            return false;
        }
        for (GreaterRequisitionTomeBlockEntity.Stock s : t.stock()) {
            if (ItemStack.isSameItemSameComponents(s.item().toStack(1), item)) {
                return true;
            }
        }
        return false;
    }

    // ---- input

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int d = dy > 0 ? -1 : 1;
        if (gridAt(mx, my) != -2) {
            int maxRow = Math.max(0, (menu.all().size() + GreaterTomeMenu.COLUMNS - 1) / GreaterTomeMenu.COLUMNS - GreaterTomeMenu.ROWS);
            gridScroll = Math.max(0, Math.min(maxRow, gridScroll + d));
            return true;
        }
        if (mx - leftPos >= 182) {
            scroll[tab] = Math.max(0, Math.min(Math.max(0, lines() - shown()), scroll[tab] + d));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        shift = hasShiftDown();
        ctrl = hasControlDown();
        if (click(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        held = HELD_NONE;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean click(double mx, double my, int button) {
        double x = mx - leftPos, y = my - topPos;
        for (int i = 0; i < 3; i++) {
            if (in(x, y, TAB_X + i * TAB_STEP, 2, TAB_W, 18)) {
                tab = i;
                return true;
            }
        }
        int g = gridAt(mx, my);
        if (g != -2) {
            if (!menu.getCarried().isEmpty()) {
                send(GreaterTomeMenu.SELECT_CARRIED);
            } else if (g >= 0) {
                send(GreaterTomeMenu.SELECT + g);
            }
            return true;
        }
        if (in(x, y, MINUS_X, BTN_Y, STEP_W, BTN_H) || in(x, y, PLUS_X, BTN_Y, STEP_W, BTN_H)) {
            boolean plus = x >= PLUS_X;
            held = plus ? HELD_PLUS : HELD_MINUS;
            send(shift ? (plus ? GreaterTomeMenu.PLUS_STACK : GreaterTomeMenu.MINUS_STACK)
                    : ctrl ? (plus ? GreaterTomeMenu.PLUS_TEN : GreaterTomeMenu.MINUS_TEN)
                    : (plus ? GreaterTomeMenu.PLUS : GreaterTomeMenu.MINUS));
            return true;
        }
        if (in(x, y, CHECK_X, BTN_Y, BIG_W, BTN_H)) {
            held = HELD_CHECK;
            send(GreaterTomeMenu.ORDER);
            return true;
        }
        if (in(x, y, LOCK_X, BTN_Y, BIG_W, BTN_H)) {
            held = HELD_LOCK;
            send(GreaterTomeMenu.STOCK);
            return true;
        }
        GreaterRequisitionTomeBlockEntity current = tome();
        int line = lineAt(mx, my);
        if (line >= 0 && current != null) {
            int ry = ROW_Y + (line - scroll[tab]) * ROW_H;
            if (tab == 1 && button == 0) {
                boolean minus = in(x, y, SMALL_MINUS_X, ry + SMALL_DY, SMALL, SMALL);
                boolean plus = in(x, y, SMALL_PLUS_X, ry + SMALL_DY, SMALL, SMALL);
                if (minus || plus) {
                    held = HELD_LINE + line * 2 + (plus ? 1 : 0);
                    send(new TomeLineAction(current.stock().get(line).id(), (plus ? 1 : 0) + (shift ? 2 : 0)).button());
                    return true;
                }
            }
            if (button == 1 && tab < 2) {
                int target = tab == 0 ? current.orders().get(line).id() : current.stock().get(line).id();
                int action = tab == 0 ? TomeLineAction.CANCEL_ORDER : TomeLineAction.CANCEL_STOCK;
                send(new TomeLineAction(target, action).button());
                scroll[tab] = Math.max(0, Math.min(scroll[tab], lines() - 1 - shown()));
                return true;
            }
        }
        return false;
    }

    // ---- drawing

    private void blit(GuiGraphics g, int x, int y, int u, int v, int w, int h) {
        blit(g, TEX, x, y, u, v, w, h, TW, TH);
    }

    private void barBlit(GuiGraphics g, int x, int y, int u, int v, int w, int h) {
        blit(g, BARS, x, y, u, v, w, h, BAR_TEX, BAR_TEX);
    }

    /** Items drawn in between switch blending off, and the shadows and highlights are translucent. */
    private static void blit(GuiGraphics g, ResourceLocation tex, int x, int y, int u, int v, int w, int h, int tw, int th) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(tex, x, y, (float) u, (float) v, w, h, tw, th);
        RenderSystem.disableBlend();
    }

    private void text(GuiGraphics g, String s, int x, int y, int color) {
        g.drawString(font, s, x, y, color, false);
    }

    private void text(GuiGraphics g, Component s, int x, int y, int color) {
        g.drawString(font, s, x, y, color, false);
    }

    private void textRight(GuiGraphics g, String s, int right, int y, int color) {
        g.drawString(font, s, right - font.width(s), y, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float a) {
        super.render(g, mouseX, mouseY, a);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float a, int mouseX, int mouseY) {
        background(g, mouseX, mouseY);
    }

    private void background(GuiGraphics g, int mouseX, int mouseY) {
        int x0 = leftPos, y0 = topPos;
        scroll[tab] = Math.min(scroll[tab], Math.max(0, lines() - shown()));   // lines can go while the screen is open
        // tabs like the creative inventory's: the unselected ones go behind the panel, the selected one over it
        for (int i = 0; i < 3; i++) {
            if (i != tab) {
                blit(g, x0 + TAB_X + i * TAB_STEP, y0 + 4, 390, 0, TAB_W, 19);
            }
        }
        blit(g, x0, y0, 0, 0, imageWidth, imageHeight);
        blit(g, x0 + TAB_X + tab * TAB_STEP, y0 + 2, 340, 0, TAB_W, 21);
        GreaterRequisitionTomeBlockEntity t = tome();
        // the grid
        List<ArchiveMenu.Entry> all = menu.all();
        for (int slot = 0; slot < PAGE; slot++) {
            int i = gridScroll * GreaterTomeMenu.COLUMNS + slot;
            if (i >= all.size()) {
                break;
            }
            int x = x0 + GRID_X + (slot % GreaterTomeMenu.COLUMNS) * 18;
            int y = y0 + GRID_Y + (slot / GreaterTomeMenu.COLUMNS) * 18;
            ArchiveMenu.Entry e = all.get(i);
            g.renderItem(e.item(), x, y);
            g.renderItemDecorations(font, e.item(), x, y, "");
            SlotCount.draw(g, font, e.stored() > 0 ? compact(e.stored()) : "", x, y);
            if (i == menu.selected()) {
                blit(g, x - 1, y - 1, 340, 56, 18, 18);
            }
        }
        // the buttons
        button(g, MINUS_X, MINUS_U, STEP_W, HELD_MINUS, mouseX, mouseY);
        button(g, PLUS_X, PLUS_U, STEP_W, HELD_PLUS, mouseX, mouseY);
        button(g, CHECK_X, CHECK_U, BIG_W, HELD_CHECK, mouseX, mouseY);
        button(g, LOCK_X, stocked(menu.selectedItem()) ? SHUT_U : OPEN_U, BIG_W, HELD_LOCK, mouseX, mouseY);
        String amt = Integer.toString(menu.amount());
        text(g, amt, x0 + FIELD_X + (FIELD_W + 1 - font.width(amt)) / 2, y0 + BTN_Y + 5, 0xFFF5E088);
        // the parchment
        if (t == null) {
            return;
        }
        if (!t.missing().isEmpty()) {
            blit(g, x0 + TAB_X + 2 * TAB_STEP + TAB_W - 8, y0 + (tab == 2 ? 7 : 8), 452, 36, 5, 9);
        }
        switch (tab) {
            case 0 -> orders(g, t, x0, y0);
            case 1 -> stock(g, t, x0, y0, mouseX, mouseY);
            default -> missing(g, t, x0, y0);
        }
    }

    /** A button's sprite row or column: 0 normal, 1 under the mouse, 2 held down. */
    private int state(int id, boolean hovered) {
        return held == id ? 2 : hovered ? 1 : 0;
    }

    private void button(GuiGraphics g, int x, int u, int w, int id, int mouseX, int mouseY) {
        int state = state(id, in(mouseX - leftPos, mouseY - topPos, x, BTN_Y, w, BTN_H));
        blit(g, leftPos + x, topPos + BTN_Y, u, BTN_V + state * BTN_H, w, BTN_H);
    }

    /** A step button on a stock line; y is on the screen. */
    private void smallButton(GuiGraphics g, int x, int y, int line, boolean plus, int mouseX, int mouseY) {
        int state = state(HELD_LINE + line * 2 + (plus ? 1 : 0), in(mouseX - leftPos, mouseY, x, y, SMALL, SMALL));
        blit(g, leftPos + x - PAD, y - PAD, SMALL_U + state * SMALL_CELL, SMALL_V + (plus ? SMALL_CELL : 0), SMALL_CELL, SMALL_CELL);
    }

    /** How much of the braid is drawn: none of it at 0, all of it only when complete, and some of it in between. */
    private static int fill(int n, int of) {
        if (of <= 0 || n <= 0) {
            return 0;
        }
        return n >= of ? FILL_W : Math.clamp((2L * FILL_W * n + of - 1) / (2L * of), 1, FILL_W - 1);
    }

    /** The braid bar of the line whose top is at y. The sprites carry lit gems; the other colours go over them. */
    private void bar(GuiGraphics g, int y, int n, int of, boolean stock) {
        int x = leftPos + BAR_X - PAD;
        int top = y + BAR_DY - PAD;
        int fill = fill(n, of);
        if (fill == 0) {
            barBlit(g, x, top, 0, EMPTY_V, BAR_W, BAR_H);
            gems(g, x, top, stock ? GEM_LOW : GEM_OFF);
            return;
        }
        int frame = (int) (Util.getMillis() / FRAME_MS % FRAMES);
        int u = frame % 4 * BAR_W, v = frame / 4 * BAR_H;
        if (fill == FILL_W) {
            barBlit(g, x, top, u, v, BAR_W, BAR_H);
            if (stock) {
                gems(g, x, top, GEM_MET);
            }
            return;
        }
        int tip = FILL_X + fill - 1 - TIP_BACK, after = tip + TIP_W;
        barBlit(g, x, top, u, v, tip, BAR_H);
        barBlit(g, x + tip, top, (fill - 1) % TIP_COLS * TIP_W, TIP_V + ((fill - 1) / TIP_COLS + frame * 3) * BAR_H, TIP_W, BAR_H);
        barBlit(g, x + after, top, after, EMPTY_V, BAR_W - after, BAR_H);
    }

    private void gems(GuiGraphics g, int x, int y, int gem) {
        int u = GEM_U + gem * 4;
        barBlit(g, x + GEM_LEFT, y + GEM_DY, u, EMPTY_V, GEM_W, GEM_H);
        barBlit(g, x + GEM_RIGHT, y + GEM_DY, u, EMPTY_V, GEM_W, GEM_H);
    }

    private void orders(GuiGraphics g, GreaterRequisitionTomeBlockEntity t, int x0, int y0) {
        List<GreaterRequisitionTomeBlockEntity.CraftOrder> list = t.orders();
        int waiting = 0;
        for (int i = 0; i < list.size(); i++) {
            GreaterRequisitionTomeBlockEntity.CraftOrder o = list.get(i);
            GreaterRequisitionTomeBlockEntity.Need need = t.waiting(o.id());
            if (need != null) {
                waiting++;
            }
            int row = i - scroll[0];
            if (row < 0 || row >= ROWS_SHOWN) {
                continue;
            }
            int y = y0 + ROW_Y + row * ROW_H;
            g.renderItem(o.item().toStack(1), x0 + RX, y + 5);
            text(g, "x" + o.wanted(), x0 + RX + 20, y + 3, INK);
            textRight(g, o.made() + "/" + o.wanted(), x0 + RIGHT_EDGE, y + 3, INK);
            if (need == null) {
                bar(g, y, o.made(), o.wanted(), false);
            } else {
                Component needs = Component.translatable("automagia.greater_tome.needs");
                text(g, needs, x0 + RX + 20, y + 15, RED);
                int ix = x0 + RX + 22 + font.width(needs);
                g.renderItem(need.item().toStack(1), ix, y + 10);
                text(g, compact(need.count()), ix + 18, y + 15, RED);
                blit(g, x0 + RIGHT_EDGE - 9, y + 14, 440, 36, 9, 9);
            }
        }
        footer(g, x0, y0, list.isEmpty() ? Component.translatable("automagia.greater_tome.no_orders")
                : Component.translatable(list.size() == 1 ? "automagia.greater_tome.order_footer"
                        : "automagia.greater_tome.orders_footer", list.size(), waiting));
    }

    private void stock(GuiGraphics g, GreaterRequisitionTomeBlockEntity t, int x0, int y0, int mouseX, int mouseY) {
        List<GreaterRequisitionTomeBlockEntity.Stock> list = t.stock();
        for (int i = scroll[1]; i < list.size() && i - scroll[1] < ROWS_SHOWN; i++) {
            GreaterRequisitionTomeBlockEntity.Stock s = list.get(i);
            int y = y0 + ROW_Y + (i - scroll[1]) * ROW_H;
            g.renderItem(s.item().toStack(1), x0 + RX, y + 5);
            blit(g, x0 + RX + 20, y + 2, 430, 36, 7, 9);
            int color = s.have() >= s.target() ? GREEN : s.have() == 0 ? RED : INK;
            text(g, compact(s.have()) + "/" + compact(s.target()), x0 + RX + 30, y + 3, color);
            smallButton(g, SMALL_MINUS_X, y + SMALL_DY, i, false, mouseX, mouseY);
            smallButton(g, SMALL_PLUS_X, y + SMALL_DY, i, true, mouseX, mouseY);
            String target = compact(s.target());
            text(g, target, x0 + 307 - font.width(target) / 2, y + 3, INK);
            bar(g, y, s.have(), s.target(), true);
        }
        if (list.isEmpty()) {
            footer(g, x0, y0, Component.translatable("automagia.greater_tome.no_stock"));
        }
    }

    private void missing(GuiGraphics g, GreaterRequisitionTomeBlockEntity t, int x0, int y0) {
        List<GreaterRequisitionTomeBlockEntity.Need> list = t.missing();
        text(g, Component.translatable("automagia.greater_tome.short"), x0 + RX, y0 + ROW_Y, FAINT);
        text(g, Component.translatable("automagia.greater_tome.for"), x0 + 262, y0 + ROW_Y, FAINT);
        for (int i = scroll[2]; i < list.size() && i - scroll[2] < MISS_SHOWN; i++) {
            GreaterRequisitionTomeBlockEntity.Need n = list.get(i);
            int y = y0 + MISS_Y + (i - scroll[2]) * MISS_H;
            ItemStack item = n.item().toStack(1);
            g.renderItem(item, x0 + RX, y + 2);
            int left = RX + 19;
            int after = left + font.width(compact(n.count())) + 4;
            List<String> name = lines(item.getHoverName().getString(), NAME_EDGE - after, NAME_EDGE - left);
            text(g, compact(n.count()), x0 + left, name.size() == 1 ? y + 6 : y + 1, RED);
            name(g, name, x0 + after, x0 + left, y);
            ItemStack forItem = n.forItem().toStack(1);
            g.renderItem(forItem, x0 + 262, y + 2);
            name(g, lines(forItem.getHoverName().getString(), RIGHT_EDGE - 282, RIGHT_EDGE - 282), x0 + 281, x0 + 281, y);
        }
        if (list.isEmpty()) {
            footer(g, x0, y0, Component.translatable("automagia.greater_tome.none_missing"));
        }
    }

    /** One line in the middle of the row, or two filling it. */
    private void name(GuiGraphics g, List<String> lines, int x1, int x2, int y) {
        text(g, lines.get(0), x1, lines.size() == 1 ? y + 6 : y + 1, INK);
        if (lines.size() > 1) {
            text(g, lines.get(1), x2, y + 10, INK);
        }
    }

    /** The name on one line if it fits, else on two, split between words; an ellipsis ends what is still too long. */
    private List<String> lines(String name, int first, int second) {
        if (font.width(name) <= first) {
            return List.of(name);
        }
        int split = -1;
        for (int i = name.indexOf(' '); i >= 0 && font.width(name.substring(0, i)) <= first; i = name.indexOf(' ', i + 1)) {
            split = i;
        }
        if (split < 0) {
            return second > first ? List.of("", fit(name, second)) : List.of(fit(name, first));
        }
        return List.of(name.substring(0, split), fit(name.substring(split + 1), second));
    }

    private String fit(String s, int width) {
        return font.width(s) <= width ? s : font.plainSubstrByWidth(s, width - font.width("...")).stripTrailing() + "...";
    }

    private void footer(GuiGraphics g, int x0, int y0, Component line) {
        String s = fit(line.getString(), RIGHT_EDGE - RX + 2);
        text(g, s, x0 + RX - 1, y0 + FOOT_Y, FAINT);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        text(g, title, titleLabelX, titleLabelY, LIGHT);
        text(g, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LIGHT);
        for (int i = 0; i < 3; i++) {
            Component name = Component.translatable(TAB_KEYS[i]);
            int x = TAB_X + i * TAB_STEP + (TAB_W - font.width(name)) / 2 - (i == 2 && tome() != null && !tome().missing().isEmpty() ? 3 : 0);
            text(g, name, x, i == tab ? 8 : 9, i == tab ? LIGHT : 0xFFB8A888);
        }
    }

    private static final String[] TAB_KEYS = {"automagia.greater_tome.tab_orders", "automagia.greater_tome.tab_stock", "automagia.greater_tome.tab_missing"};

    @Override
    protected void renderTooltip(GuiGraphics g, int mouseX, int mouseY) {
        super.renderTooltip(g, mouseX, mouseY);
        List<Component> lines = tips(mouseX, mouseY);
        if (!lines.isEmpty()) {
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
        }
    }

    private List<Component> tips(int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        double x = mouseX - leftPos, y = mouseY - topPos;
        int gi = gridAt(mouseX, mouseY);
        if (gi >= 0 && menu.getCarried().isEmpty()) {
            ArchiveMenu.Entry e = menu.all().get(gi);
            lines.add(e.item().getHoverName());
            lines.add(Component.translatable("automagia.archive.stored", e.stored()).withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (in(x, y, MINUS_X, BTN_Y, PLUS_X + STEP_W - MINUS_X, BTN_H)) {
            ItemStack sel = menu.selectedItem();
            if (!sel.isEmpty()) {
                lines.add(sel.getHoverName());
            }
            lines.add(Component.translatable("automagia.greater_tome.amount_tip").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (in(x, y, CHECK_X, BTN_Y, BIG_W, BTN_H)) {
            lines.add(Component.translatable("automagia.greater_tome.order_tip"));
            return lines;
        }
        if (in(x, y, LOCK_X, BTN_Y, BIG_W, BTN_H)) {
            lines.add(Component.translatable("automagia.greater_tome.stock_tip"));
            return lines;
        }
        GreaterRequisitionTomeBlockEntity t = tome();
        int line = lineAt(mouseX, mouseY);
        if (t == null || line < 0) {
            return lines;
        }
        switch (tab) {
            case 0 -> {
                GreaterRequisitionTomeBlockEntity.CraftOrder o = t.orders().get(line);
                lines.add(o.item().toStack(1).getHoverName());
                GreaterRequisitionTomeBlockEntity.Need need = t.waiting(o.id());
                if (need != null) {
                    lines.add(Component.translatable("automagia.greater_tome.needs_tip", need.count(),
                            need.item().toStack(1).getHoverName()).withStyle(ChatFormatting.RED));
                }
                lines.add(Component.translatable("automagia.greater_tome.cancel_tip").withStyle(ChatFormatting.GRAY));
            }
            case 1 -> {
                lines.add(t.stock().get(line).item().toStack(1).getHoverName());
                lines.add(Component.translatable("automagia.greater_tome.target_tip").withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable("automagia.greater_tome.cancel_tip").withStyle(ChatFormatting.GRAY));
            }
            default -> {
                GreaterRequisitionTomeBlockEntity.Need n = t.missing().get(line);
                lines.add(Component.translatable("automagia.greater_tome.needs_tip", n.count(),
                        n.item().toStack(1).getHoverName()).withStyle(ChatFormatting.RED));
                lines.add(Component.translatable("automagia.greater_tome.for_tip", n.forItem().toStack(1).getHoverName())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        return lines;
    }

    static String compact(int n) {
        return ArchiveMenu.compact(n);
    }

    /** The tabs and the right parchment, which stick out past an ordinary screen: recipe viewers keep clear of them. */
    public java.util.List<net.minecraft.client.renderer.Rect2i> extraAreas() {
        return java.util.List.of(new net.minecraft.client.renderer.Rect2i(leftPos + TAB_X, topPos, imageWidth - TAB_X, 20),
                new net.minecraft.client.renderer.Rect2i(leftPos + 182, topPos + 20, imageWidth - 182, imageHeight - 20));
    }
}
