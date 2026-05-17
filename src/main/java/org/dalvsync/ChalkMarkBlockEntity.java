package org.dalvsync;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.Arrays;
import java.util.UUID;

public class ChalkMarkBlockEntity extends BlockEntity {
    public static final int DRAWING_SIZE = 16;
    public static final int PIXEL_COUNT = DRAWING_SIZE * DRAWING_SIZE;
    public static final int COLOR_MASK = 0x00FFFFFF;
    public static final int GLOWING_FLAG = 0x01000000;
    public static final int WAXED_FLAG = 0x02000000;
    public static final int PIXEL_MASK = COLOR_MASK | GLOWING_FLAG | WAXED_FLAG;

    private static final int ENVIRONMENT_CHECK_INTERVAL = 20;
    private static final String DRAWING_COLORS_KEY = "DrawingColors";
    private static final String DRAWING_UP_KEY = "DrawingUp";
    private static final String LEGACY_DRAWING_KEY = "Drawing";

    private int[] drawing = new int[PIXEL_COUNT];
    private Direction drawingUpDirection = Direction.UP;
    private UUID ownerUuid;
    private int environmentCheckTicks;

    public ChalkMarkBlockEntity(BlockPos pos, BlockState state) {
        super(ChalkPlus.CHALK_MARK_BLOCK_ENTITY, pos, state);
    }

    public int[] getDrawing() {
        return Arrays.copyOf(this.drawing, this.drawing.length);
    }

    public void setDrawing(int[] drawing) {
        Arrays.fill(this.drawing, 0);
        if (drawing != null) {
            System.arraycopy(drawing, 0, this.drawing, 0, Math.min(drawing.length, this.drawing.length));
            for (int i = 0; i < this.drawing.length; i++) {
                this.drawing[i] = sanitizePixel(this.drawing[i]);
            }
        }
        this.markDirty();
    }

    public Direction getDrawingUpDirection() {
        return this.drawingUpDirection;
    }

    public void setDrawingUpDirection(Direction drawingUpDirection) {
        this.drawingUpDirection = drawingUpDirection == null ? Direction.UP : drawingUpDirection;
        this.markDirty();
    }

    public void clearDrawing() {
        Arrays.fill(this.drawing, 0);
        this.markDirty();
    }

    public boolean hasDrawing() {
        return hasDrawing(this.drawing);
    }

    public boolean hasGlowingDrawing() {
        return hasGlowingPixels(this.drawing);
    }

    public boolean hasWaxedDrawing() {
        return hasWaxedPixels(this.drawing);
    }

    public boolean removeNonWaxedPixels() {
        boolean changed = false;
        for (int i = 0; i < this.drawing.length; i++) {
            if (hasPixelColor(this.drawing[i]) && !isPixelWaxed(this.drawing[i])) {
                this.drawing[i] = 0;
                changed = true;
            }
        }

        if (changed) {
            this.markDirty();
        }

        return changed;
    }

    public static int encodePixel(int color, boolean glowing, boolean waxed) {
        int pixel = color & COLOR_MASK;
        if (pixel == 0) {
            return 0;
        }

        if (glowing) {
            pixel |= GLOWING_FLAG;
        }

        if (waxed) {
            pixel |= WAXED_FLAG;
        }

        return pixel;
    }

    public static int sanitizePixel(int pixel) {
        pixel &= PIXEL_MASK;
        return hasPixelColor(pixel) ? pixel : 0;
    }

    public static int getPixelColor(int pixel) {
        return pixel & COLOR_MASK;
    }

    public static boolean hasPixelColor(int pixel) {
        return getPixelColor(pixel) != 0;
    }

    public static boolean isPixelGlowing(int pixel) {
        return (pixel & GLOWING_FLAG) != 0;
    }

    public static boolean isPixelWaxed(int pixel) {
        return (pixel & WAXED_FLAG) != 0;
    }

    public static boolean hasDrawing(int[] drawing) {
        if (drawing == null) {
            return false;
        }

        for (int pixel : drawing) {
            if (hasPixelColor(pixel)) {
                return true;
            }
        }

        return false;
    }

    public static boolean hasGlowingPixels(int[] drawing) {
        if (drawing == null) {
            return false;
        }

        for (int pixel : drawing) {
            if (hasPixelColor(pixel) && isPixelGlowing(pixel)) {
                return true;
            }
        }

        return false;
    }

    public static boolean hasWaxedPixels(int[] drawing) {
        if (drawing == null) {
            return false;
        }

        for (int pixel : drawing) {
            if (hasPixelColor(pixel) && isPixelWaxed(pixel)) {
                return true;
            }
        }

        return false;
    }

    public UUID getOwnerUuid() {
        return this.ownerUuid;
    }

    public void setOwnerUuid(UUID ownerUuid) {
        this.ownerUuid = ownerUuid;
        this.markDirty();
    }

    public void sync() {
        if (this.world instanceof ServerWorld) {
            ((ServerWorld) this.world).getChunkManager().markForUpdate(this.pos);
        }
    }

    public static void tick(World world, BlockPos pos, BlockState state, ChalkMarkBlockEntity blockEntity) {
        if (!(world instanceof ServerWorld)) {
            return;
        }

        blockEntity.environmentCheckTicks++;
        if (blockEntity.environmentCheckTicks < ENVIRONMENT_CHECK_INTERVAL) {
            return;
        }
        blockEntity.environmentCheckTicks = 0;

        if (!(state.getBlock() instanceof ChalkMarkBlock)) {
            return;
        }

        ((ChalkMarkBlock) state.getBlock()).tryWashByEnvironment((ServerWorld) world, pos, state, world.random);
    }

    @Override
    protected void readNbt(NbtCompound tag, RegistryWrapper.WrapperLookup registryLookup) {
        super.readNbt(tag, registryLookup);
        BlockState state = this.getCachedState();
        if (tag.contains(DRAWING_COLORS_KEY, 11)) {
            this.setDrawing(tag.getIntArray(DRAWING_COLORS_KEY));
        } else if (tag.contains(LEGACY_DRAWING_KEY, 7)) {
            this.setLegacyDrawing(tag.getByteArray(LEGACY_DRAWING_KEY), state);
        } else {
            this.clearDrawing();
        }

        if (tag.contains(DRAWING_UP_KEY, 8)) {
            Direction direction = getDirectionByName(tag.getString(DRAWING_UP_KEY));
            this.drawingUpDirection = direction == null ? Direction.UP : direction;
        } else {
            this.drawingUpDirection = Direction.UP;
        }

        this.ownerUuid = tag.containsUuid("Owner") ? tag.getUuid("Owner") : null;
    }

    @Override
    protected void writeNbt(NbtCompound tag, RegistryWrapper.WrapperLookup registryLookup) {
        super.writeNbt(tag, registryLookup);
        tag.putIntArray(DRAWING_COLORS_KEY, this.drawing);
        tag.putString(DRAWING_UP_KEY, this.drawingUpDirection.getName());
        if (this.ownerUuid != null) {
            tag.putUuid("Owner", this.ownerUuid);
        }

    }

    @Override
    public BlockEntityUpdateS2CPacket toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt(RegistryWrapper.WrapperLookup registryLookup) {
        return this.createNbt(registryLookup);
    }

    private void setLegacyDrawing(byte[] drawing, BlockState state) {
        int color = state.getBlock() instanceof ChalkMarkBlock
            ? ((ChalkMarkBlock) state.getBlock()).getTintColor()
            : 0xFFFFFF;
        Arrays.fill(this.drawing, 0);
        for (int i = 0; i < Math.min(drawing.length, this.drawing.length); i++) {
            if (drawing[i] != 0) {
                this.drawing[i] = color & COLOR_MASK;
            }
        }
        this.markDirty();
    }

    private static Direction getDirectionByName(String name) {
        for (Direction direction : Direction.values()) {
            if (direction.getName().equals(name)) {
                return direction;
            }
        }

        return null;
    }
}
