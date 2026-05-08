package org.dalvsync;

import net.minecraft.util.DyeColor;

public final class ChalkColors {
    private ChalkColors() {
    }

    public static int getTintColor(DyeColor color) {
        switch (color) {
            case WHITE:
                return 0xFFFFFF;
            case ORANGE:
                return 0xE16201;
            case MAGENTA:
                return 0xAA32A0;
            case LIGHT_BLUE:
                return 0x258AC8;
            case YELLOW:
                return 0xF0FF15;
            case LIME:
                return 0x5FAA19;
            case PINK:
                return 0xD6658F;
            case GRAY:
                return 0x292929;
            case LIGHT_GRAY:
                return 0x8B8B8B;
            case CYAN:
                return 0x157687;
            case PURPLE:
                return 0x641F9C;
            case BLUE:
                return 0x2C2E8E;
            case BROWN:
                return 0x613C20;
            case GREEN:
                return 0x495B24;
            case RED:
                return 0x8F2121;
            case BLACK:
            default:
                return 0x171717;
        }
    }
}
