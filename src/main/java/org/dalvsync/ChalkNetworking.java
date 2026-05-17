package org.dalvsync;

import java.util.Arrays;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public final class ChalkNetworking {
    public static final CustomPayload.Id<SaveDrawingPayload> SAVE_DRAWING = new CustomPayload.Id<>(ChalkPlus.id("save_drawing"));
    public static final CustomPayload.Id<SyncDrawingPayload> SYNC_DRAWING = new CustomPayload.Id<>(ChalkPlus.id("sync_drawing"));

    private static final double MAX_DRAWING_DISTANCE_SQUARED = 8.0D * 8.0D;
    private static final double SYNC_DISTANCE_SQUARED = 64.0D * 64.0D;
    private static boolean payloadTypesRegistered;

    private ChalkNetworking() {
    }

    public static void registerPayloadTypes() {
        if (payloadTypesRegistered) {
            return;
        }

        PayloadTypeRegistry.playC2S().register(SAVE_DRAWING, SaveDrawingPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SYNC_DRAWING, SyncDrawingPayload.CODEC);
        payloadTypesRegistered = true;
    }

    public static void registerServerReceivers() {
        registerPayloadTypes();
        ServerPlayNetworking.registerGlobalReceiver(SAVE_DRAWING, (payload, context) ->
            saveDrawing(context.player(), payload.markPos(), payload.facing(), payload.hand(), payload.drawingUpDirection(), payload.drawing())
        );
    }

    private static void saveDrawing(ServerPlayerEntity player, BlockPos markPos, Direction facing, Hand hand, Direction drawingUpDirection, int[] drawing) {
        if (player.squaredDistanceTo(Vec3d.ofCenter(markPos)) > MAX_DRAWING_DISTANCE_SQUARED) {
            return;
        }

        ItemStack stack = player.getStackInHand(hand);
        if (!(stack.getItem() instanceof ChalkItem)) {
            return;
        }

        ChalkItem chalk = (ChalkItem) stack.getItem();
        ServerWorld world = (ServerWorld) player.getWorld();
        BlockState replacedState = world.getBlockState(markPos);
        boolean replacingMark = isSameSurfaceMark(replacedState, facing);
        boolean occupiedByOtherMark = replacedState.getBlock() instanceof ChalkMarkBlock && !replacingMark;
        if (occupiedByOtherMark) {
            return;
        }

        int[] previousDrawing = replacingMark ? getExistingDrawing(world, markPos) : new int[ChalkMarkBlockEntity.PIXEL_COUNT];
        int chalkPixel = ChalkMarkBlockEntity.encodePixel(chalk.getTintColor(), chalk.isGlowing(), chalk.isWaxed());
        int[] sanitizedDrawing = sanitizeDrawing(drawing, previousDrawing, chalkPixel);
        int paintedPixels = countPaintedPixels(previousDrawing, sanitizedDrawing, chalkPixel);
        Direction normalizedDrawingUpDirection = normalizeDrawingUpDirection(facing, drawingUpDirection, player.getHorizontalFacing());

        if (!ChalkMarkBlockEntity.hasDrawing(sanitizedDrawing)) {
            if (replacingMark) {
                world.removeBlock(markPos, false);
            }

            return;
        }

        if (replacingMark) {
            facing = replacedState.get(ChalkMarkBlock.FACING);
            normalizedDrawingUpDirection = normalizeDrawingUpDirection(
                facing,
                getExistingDrawingUpDirection(world, markPos, normalizedDrawingUpDirection),
                player.getHorizontalFacing()
            );
        }

        BlockPos supportPos = markPos.offset(facing.getOpposite());
        BlockState supportState = world.getBlockState(supportPos);
        if (!supportState.isSideSolidFullSquare(world, supportPos, facing)) {
            return;
        }

        FluidState fluidState = replacedState.getFluidState();
        boolean hasFluid = !fluidState.isEmpty();
        boolean isWater = fluidState.getFluid() == Fluids.WATER || fluidState.getFluid() == Fluids.FLOWING_WATER;

        if (!replacingMark && !replacedState.isReplaceable() && !hasFluid) {
            return;
        }

        if (hasFluid && !(chalk.isWaxed() && isWater)) {
            return;
        }

        ChalkMarkBlock markBlock = getPlacementMarkBlock(replacedState, replacingMark, chalk);
        boolean hasGlowingPixels = ChalkMarkBlockEntity.hasGlowingPixels(sanitizedDrawing);
        boolean hasWaxedPixels = ChalkMarkBlockEntity.hasWaxedPixels(sanitizedDrawing);
        BlockState placementState = markBlock.getDefaultState()
            .with(ChalkMarkBlock.FACING, facing)
            .with(ChalkMarkBlock.SYMBOL, ChalkSymbol.DOT)
            .with(ChalkMarkBlock.GLOWING, hasGlowingPixels)
            .with(ChalkMarkBlock.WAXED, hasWaxedPixels)
            .with(ChalkMarkBlock.CUSTOM, true)
            .with(ChalkMarkBlock.WATERLOGGED, hasWaxedPixels && isWater);

        if (!markBlock.canPlaceAt(placementState, world, markPos)) {
            return;
        }

        world.setBlockState(markPos, placementState, 3);
        if (placementState.get(ChalkMarkBlock.WATERLOGGED)) {
            world.scheduleFluidTick(markPos, Fluids.WATER, Fluids.WATER.getTickRate(world));
        }

        ChalkMarkBlockEntity chalkMarkBlockEntity = getOrCreateDrawingBlockEntity(world, markPos);
        chalkMarkBlockEntity.setOwnerUuid(player.getUuid());
        chalkMarkBlockEntity.setDrawingUpDirection(normalizedDrawingUpDirection);
        chalkMarkBlockEntity.setDrawing(sanitizedDrawing);
        chalkMarkBlockEntity.sync();
        syncDrawingToNearbyPlayers(world, markPos, chalkMarkBlockEntity);

        if (paintedPixels > 0) {
            world.playSound(
                null,
                markPos,
                ChalkPlus.CHALK_DRAW_SOUND,
                SoundCategory.BLOCKS,
                0.75F,
                0.95F + world.random.nextFloat() * 0.1F
            );
        }

        if (!player.getAbilities().creativeMode && paintedPixels > 0) {
            stack.damage(paintedPixels, player, getEquipmentSlot(hand));
        }

        ChalkAdvancements.grantMarkPlaced(player, chalk);
    }

    private static int[] getExistingDrawing(ServerWorld world, BlockPos pos) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity instanceof ChalkMarkBlockEntity) {
            return ((ChalkMarkBlockEntity) blockEntity).getDrawing();
        }

        return new int[ChalkMarkBlockEntity.PIXEL_COUNT];
    }

    private static Direction getExistingDrawingUpDirection(ServerWorld world, BlockPos pos, Direction fallback) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity instanceof ChalkMarkBlockEntity) {
            return ((ChalkMarkBlockEntity) blockEntity).getDrawingUpDirection();
        }

        return fallback;
    }

    private static boolean isSameSurfaceMark(BlockState state, Direction facing) {
        return state.getBlock() instanceof ChalkMarkBlock && state.get(ChalkMarkBlock.FACING) == facing;
    }

    private static ChalkMarkBlock getPlacementMarkBlock(BlockState replacedState, boolean replacingMark, ChalkItem chalk) {
        if (replacingMark && replacedState.get(ChalkMarkBlock.CUSTOM)) {
            return (ChalkMarkBlock) replacedState.getBlock();
        }

        return chalk.getMarkBlock();
    }

    private static Direction normalizeDrawingUpDirection(Direction facing, Direction drawingUpDirection, Direction playerHorizontalFacing) {
        if (drawingUpDirection != null && drawingUpDirection.getAxis() != facing.getAxis()) {
            return drawingUpDirection;
        }

        if (facing.getAxis() == Direction.Axis.Y) {
            return playerHorizontalFacing == null || playerHorizontalFacing.getAxis() == Direction.Axis.Y
                ? Direction.NORTH
                : playerHorizontalFacing;
        }

        return Direction.UP;
    }

    private static ChalkMarkBlockEntity getOrCreateDrawingBlockEntity(ServerWorld world, BlockPos pos) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity instanceof ChalkMarkBlockEntity) {
            return (ChalkMarkBlockEntity) blockEntity;
        }

        ChalkMarkBlockEntity chalkMarkBlockEntity = new ChalkMarkBlockEntity(pos, world.getBlockState(pos));
        world.addBlockEntity(chalkMarkBlockEntity);
        return chalkMarkBlockEntity;
    }

    private static int[] sanitizeDrawing(int[] drawing, int[] previousDrawing, int chalkPixel) {
        int[] sanitizedDrawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
        for (int i = 0; i < sanitizedDrawing.length; i++) {
            int incomingPixel = i < drawing.length ? ChalkMarkBlockEntity.sanitizePixel(drawing[i]) : 0;
            int previousPixel = i < previousDrawing.length ? ChalkMarkBlockEntity.sanitizePixel(previousDrawing[i]) : 0;
            if (!ChalkMarkBlockEntity.hasPixelColor(incomingPixel)) {
                sanitizedDrawing[i] = 0;
            } else if (ChalkMarkBlockEntity.getPixelColor(incomingPixel) == ChalkMarkBlockEntity.getPixelColor(chalkPixel)) {
                sanitizedDrawing[i] = chalkPixel;
            } else {
                sanitizedDrawing[i] = ChalkMarkBlockEntity.hasPixelColor(previousPixel) ? previousPixel : 0;
            }
        }

        return sanitizedDrawing;
    }

    private static int countPaintedPixels(int[] previousDrawing, int[] drawing, int chalkPixel) {
        int paintedPixels = 0;
        for (int i = 0; i < drawing.length; i++) {
            int previousPixel = i < previousDrawing.length ? ChalkMarkBlockEntity.sanitizePixel(previousDrawing[i]) : 0;
            if (ChalkMarkBlockEntity.sanitizePixel(drawing[i]) == chalkPixel && previousPixel != chalkPixel) {
                paintedPixels++;
            }
        }

        return paintedPixels;
    }

    private static void syncDrawingToNearbyPlayers(ServerWorld world, BlockPos pos, ChalkMarkBlockEntity blockEntity) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (player.squaredDistanceTo(Vec3d.ofCenter(pos)) <= SYNC_DISTANCE_SQUARED) {
                ServerPlayNetworking.send(player, new SyncDrawingPayload(pos, blockEntity.getDrawingUpDirection(), blockEntity.getDrawing()));
            }
        }
    }

    private static EquipmentSlot getEquipmentSlot(Hand hand) {
        return hand == Hand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
    }

    public record SaveDrawingPayload(BlockPos markPos, Direction facing, Hand hand, Direction drawingUpDirection, int[] drawing) implements CustomPayload {
        public static final PacketCodec<RegistryByteBuf, SaveDrawingPayload> CODEC = PacketCodec.ofStatic(
            SaveDrawingPayload::write,
            SaveDrawingPayload::read
        );

        public SaveDrawingPayload {
            drawing = sanitizeDrawingCopy(drawing);
        }

        @Override
        public CustomPayload.Id<SaveDrawingPayload> getId() {
            return SAVE_DRAWING;
        }

        @Override
        public int[] drawing() {
            return Arrays.copyOf(this.drawing, this.drawing.length);
        }

        private static SaveDrawingPayload read(RegistryByteBuf buf) {
            BlockPos markPos = buf.readBlockPos();
            Direction facing = buf.readEnumConstant(Direction.class);
            Hand hand = buf.readEnumConstant(Hand.class);
            Direction drawingUpDirection = buf.readEnumConstant(Direction.class);
            int[] drawing = readDrawing(buf);
            return new SaveDrawingPayload(markPos, facing, hand, drawingUpDirection, drawing);
        }

        private static void write(RegistryByteBuf buf, SaveDrawingPayload payload) {
            buf.writeBlockPos(payload.markPos);
            buf.writeEnumConstant(payload.facing);
            buf.writeEnumConstant(payload.hand);
            buf.writeEnumConstant(payload.drawingUpDirection);
            writeDrawing(buf, payload.drawing);
        }
    }

    public record SyncDrawingPayload(BlockPos pos, Direction drawingUpDirection, int[] drawing) implements CustomPayload {
        public static final PacketCodec<RegistryByteBuf, SyncDrawingPayload> CODEC = PacketCodec.ofStatic(
            SyncDrawingPayload::write,
            SyncDrawingPayload::read
        );

        public SyncDrawingPayload {
            drawing = sanitizeDrawingCopy(drawing);
        }

        @Override
        public CustomPayload.Id<SyncDrawingPayload> getId() {
            return SYNC_DRAWING;
        }

        @Override
        public int[] drawing() {
            return Arrays.copyOf(this.drawing, this.drawing.length);
        }

        private static SyncDrawingPayload read(RegistryByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            Direction drawingUpDirection = buf.readEnumConstant(Direction.class);
            int[] drawing = readDrawing(buf);
            return new SyncDrawingPayload(pos, drawingUpDirection, drawing);
        }

        private static void write(RegistryByteBuf buf, SyncDrawingPayload payload) {
            buf.writeBlockPos(payload.pos);
            buf.writeEnumConstant(payload.drawingUpDirection);
            writeDrawing(buf, payload.drawing);
        }
    }

    private static int[] readDrawing(RegistryByteBuf buf) {
        int[] drawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
        for (int i = 0; i < drawing.length; i++) {
            drawing[i] = ChalkMarkBlockEntity.sanitizePixel(buf.readInt());
        }
        return drawing;
    }

    private static void writeDrawing(RegistryByteBuf buf, int[] drawing) {
        int[] sanitizedDrawing = sanitizeDrawingCopy(drawing);
        for (int pixel : sanitizedDrawing) {
            buf.writeInt(pixel);
        }
    }

    private static int[] sanitizeDrawingCopy(int[] drawing) {
        int[] sanitizedDrawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
        if (drawing == null) {
            return sanitizedDrawing;
        }

        for (int i = 0; i < sanitizedDrawing.length && i < drawing.length; i++) {
            sanitizedDrawing[i] = ChalkMarkBlockEntity.sanitizePixel(drawing[i]);
        }
        return sanitizedDrawing;
    }
}
