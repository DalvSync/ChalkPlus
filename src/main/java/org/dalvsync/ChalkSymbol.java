package org.dalvsync;

import net.minecraft.util.StringIdentifiable;

public enum ChalkSymbol implements StringIdentifiable {
    ARROW_UP("arrow_up"),
    ARROW_RIGHT("arrow_right"),
    ARROW_DOWN("arrow_down"),
    ARROW_LEFT("arrow_left"),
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

    @Override
    public String asString() {
        return this.name;
    }
}
