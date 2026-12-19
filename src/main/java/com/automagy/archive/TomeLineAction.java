package com.automagy.archive;

/** A menu button targets a persisted line ID, which stays stable as other rows move. */
public record TomeLineAction(int lineId, int kind) {
    public static final int CANCEL_ORDER = 4, CANCEL_STOCK = 5;
    public static final int MAX_LINE_ID = Integer.MAX_VALUE >>> 3;

    public int button() {
        if (lineId < 0 || lineId > MAX_LINE_ID || kind < 0 || kind > CANCEL_STOCK) {
            throw new IllegalArgumentException("Invalid tome line action");
        }
        return Integer.MIN_VALUE | lineId << 3 | kind;
    }

    public static TomeLineAction decode(int button) {
        int kind = button & 7;
        return button < 0 && kind <= CANCEL_STOCK
                ? new TomeLineAction((button & Integer.MAX_VALUE) >>> 3, kind) : null;
    }

    int stockDelta(int stackSize) {
        int step = (kind & 2) == 0 ? 1 : stackSize;
        return (kind & 1) == 0 ? -step : step;
    }
}
