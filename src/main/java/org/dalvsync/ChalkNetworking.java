package org.dalvsync;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public final class ChalkNetworking {
    public static final Identifier SAVE_DRAWING = ChalkPlus.id("save_drawing");
    public static final Identifier SYNC_DRAWING = ChalkPlus.id("sync_drawing");

    private static final double MAX_DRAWING_DISTANCE_SQUARED = 8.0D * 8.0D;
    private static final double SYNC_DISTANCE_SQUARED = 64.0D * 64.0D;

    private ChalkNetworking() {
    }

    public static void registerServerReceivers() {
        ServerPlayNetworking.registerGlobalReceiver(SAVE_DRAWING, (server, player, handler, buf, responseSender) -> {
            BlockPos markPos = buf.readBlockPos();
            Direction facing = buf.readEnumConstant(Direction.class);
            Hand hand = buf.readEnumConstant(Hand.class);
            Direction drawingUpDirection = buf.readEnumConstant(Direction.class);
            int[] drawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
            for (int i = 0; i < drawing.length; i++) {
                drawing[i] = ChalkMarkBlockEntity.sanitizePixel(buf.readInt());
            }

            server.execute(() -> saveDrawing(player, markPos, facing, hand, drawingUpDirection, drawing));
        });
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
        ServerWorld world = player.getServerWorld();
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

        if (!replacingMark && !replacedState.getMaterial().isReplaceable() && !hasFluid) {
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
            world.getFluidTickScheduler().schedule(markPos, Fluids.WATER, Fluids.WATER.getTickRate(world));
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
            stack.damage(paintedPixels, player, brokenPlayer -> brokenPlayer.sendToolBreakStatus(hand));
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
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeBlockPos(pos);
                buf.writeEnumConstant(blockEntity.getDrawingUpDirection());
                int[] drawing = blockEntity.getDrawing();
                for (int pixel : drawing) {
                    buf.writeInt(ChalkMarkBlockEntity.sanitizePixel(pixel));
                }
                ServerPlayNetworking.send(player, SYNC_DRAWING, buf);
            }
        }
    }
}
