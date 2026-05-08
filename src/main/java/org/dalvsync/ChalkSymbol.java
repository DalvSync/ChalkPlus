package org.dalvsync;

import net.minecraft.util.StringIdentifiable;

public enum ChalkSymbol implements StringIdentifiable {
    ARROW_UP("arrow_up"),
    ARROW_UP_RIGHT("arrow_up_right"),
    ARROW_RIGHT("arrow_right"),
    ARROW_DOWN_RIGHT("arrow_down_right"),
    ARROW_DOWN("arrow_down"),
    ARROW_DOWN_LEFT("arrow_down_left"),
    ARROW_LEFT("arrow_left"),
    ARROW_UP_LEFT("arrow_up_left"),
    CROSS("cross"),
    DOT("dot");

    private static final ChalkSymbol[] VALUES = values();

    private final String name;

    ChalkSymbol(String name) {
        this.name = name;
    }

    public ChalkSymbol next() {
        return VALUES[(this.ordinal() + 1) % VALUES.length];
    }

    public ChalkSymbol nextCenter() {
        return this == DOT ? CROSS : DOT;
    }

    @Override
    public String asString() {
        return this.name;
    }
}
