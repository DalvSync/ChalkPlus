package org.dalvsync.client;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.dalvsync.ChalkItem;
import org.dalvsync.ChalkMarkBlock;
import org.dalvsync.ChalkMarkBlockEntity;
import org.dalvsync.ChalkNetworking;
import org.dalvsync.ChalkPlus;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendereregistry.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.options.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;

public class ChalkPlusClient implements ClientModInitializer {
    private static final int PENDING_DRAWING_TICKS = 20;
    private static KeyBinding openDrawingKey;
    private static final Map<BlockPos, PendingDrawing> PENDING_DRAWINGS = new HashMap<>();

    @Override
    public void onInitializeClient() {
        openDrawingKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.chalkplus.open_drawing",
            net.minecraft.client.util.InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_LEFT_ALT,
            "key.category.chalkplus"
        ));

        BlockRenderLayerMap.INSTANCE.putBlocks(
            RenderLayer.getCutout(),
            ChalkPlus.getAllMarkBlocks().toArray(new ChalkMarkBlock[0])
        );

        ColorProviderRegistry.BLOCK.register(
            (state, world, pos, tintIndex) -> tintIndex == 0 && state.getBlock() instanceof ChalkMarkBlock
                ? ((ChalkMarkBlock) state.getBlock()).getTintColor()
                : -1,
            ChalkPlus.getAllMarkBlocks().toArray(new ChalkMarkBlock[0])
        );

        ColorProviderRegistry.ITEM.register(
            (stack, tintIndex) -> tintIndex == 0 && stack.getItem() instanceof ChalkItem
                ? ((ChalkItem) stack.getItem()).getTintColor()
                : -1,
            ChalkPlus.getAllChalkItems().toArray(new Item[0])
        );

        BlockEntityRendererRegistry.INSTANCE.register(
            ChalkPlus.CHALK_MARK_BLOCK_ENTITY,
            ChalkMarkBlockEntityRenderer::new
        );

        UseBlockCallback.EVENT.register(this::openDrawingScreen);
        ClientTickEvents.END_CLIENT_TICK.register(ChalkPlusClient::applyPendingDrawings);
        ClientPlayNetworking.registerGlobalReceiver(ChalkNetworking.SYNC_DRAWING, (client, handler, buf, responseSender) -> {
            BlockPos pos = buf.readBlockPos();
            Direction drawingUpDirection = buf.readEnumConstant(Direction.class);
            int[] drawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
            for (int i = 0; i < drawing.length; i++) {
                drawing[i] = ChalkMarkBlockEntity.sanitizePixel(buf.readInt());
            }

            client.execute(() -> {
                if (client.world == null) {
                    return;
                }

                PENDING_DRAWINGS.put(pos, new PendingDrawing(drawingUpDirection, drawing));
                applyDrawing(client, pos, drawingUpDirection, drawing);
            });
        });
    }

    private ActionResult openDrawingScreen(net.minecraft.entity.player.PlayerEntity player, net.minecraft.world.World world, Hand hand, BlockHitResult hitResult) {
        if (!world.isClient || openDrawingKey == null || !openDrawingKey.isPressed()) {
            return ActionResult.PASS;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen != null) {
            return ActionResult.PASS;
        }

        ItemStack stack = player.getStackInHand(hand);
        if (!(stack.getItem() instanceof ChalkItem)) {
            return ActionResult.PASS;
        }

        BlockPos clickedPos = hitResult.getBlockPos();
        BlockState clickedState = world.getBlockState(clickedPos);
        Direction facing = hitResult.getSide();
        BlockPos markPos = clickedPos.offset(facing);

        if (clickedState.getBlock() instanceof ChalkMarkBlock) {
            markPos = clickedPos;
            facing = clickedState.get(ChalkMarkBlock.FACING);
        }

        BlockPos supportPos = markPos.offset(facing.getOpposite());
        BlockState supportState = world.getBlockState(supportPos);
        if (!supportState.isSideSolidFullSquare(world, supportPos, facing)) {
            return ActionResult.PASS;
        }

        int[] drawing = new int[ChalkMarkBlockEntity.PIXEL_COUNT];
        Direction drawingUpDirection = getDefaultDrawingUpDirection(player, facing);
        BlockEntity blockEntity = world.getBlockEntity(markPos);
        if (blockEntity instanceof ChalkMarkBlockEntity) {
            ChalkMarkBlockEntity chalkMarkBlockEntity = (ChalkMarkBlockEntity) blockEntity;
            drawing = chalkMarkBlockEntity.getDrawing();
            drawingUpDirection = normalizeDrawingUpDirection(facing, chalkMarkBlockEntity.getDrawingUpDirection(), player.getHorizontalFacing());
        }
        PendingDrawing pendingDrawing = PENDING_DRAWINGS.get(markPos);
        if (pendingDrawing != null) {
            drawing = Arrays.copyOf(pendingDrawing.drawing, pendingDrawing.drawing.length);
            drawingUpDirection = normalizeDrawingUpDirection(facing, pendingDrawing.drawingUpDirection, player.getHorizontalFacing());
        }

        int faceColor = supportState.getTopMaterialColor(world, supportPos).color;
        client.openScreen(new ChalkDrawingScreen(markPos, facing, hand, drawingUpDirection, drawing, (ChalkItem) stack.getItem(), supportState, faceColor));
        return ActionResult.FAIL;
    }

    private static void applyPendingDrawings(MinecraftClient client) {
        if (client.world == null || PENDING_DRAWINGS.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<BlockPos, PendingDrawing>> iterator = PENDING_DRAWINGS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, PendingDrawing> entry = iterator.next();
            PendingDrawing pendingDrawing = entry.getValue();
            applyDrawing(client, entry.getKey(), pendingDrawing.drawingUpDirection, pendingDrawing.drawing);
            pendingDrawing.ticksLeft--;
            if (pendingDrawing.ticksLeft <= 0) {
                iterator.remove();
            }
        }
    }

    private static boolean applyDrawing(MinecraftClient client, BlockPos pos, Direction drawingUpDirection, int[] drawing) {
        if (client.world == null) {
            return false;
        }

        BlockEntity blockEntity = client.world.getBlockEntity(pos);
        if (!(blockEntity instanceof ChalkMarkBlockEntity)) {
            return false;
        }

        BlockState state = client.world.getBlockState(pos);
        if (!(state.getBlock() instanceof ChalkMarkBlock)) {
            return false;
        }

        ChalkMarkBlockEntity chalkMarkBlockEntity = (ChalkMarkBlockEntity) blockEntity;
        chalkMarkBlockEntity.setDrawingUpDirection(normalizeDrawingUpDirection(state.get(ChalkMarkBlock.FACING), drawingUpDirection, Direction.NORTH));
        chalkMarkBlockEntity.setDrawing(drawing);
        client.world.updateListeners(pos, state, state, 3);
        return true;
    }

    private static Direction getDefaultDrawingUpDirection(net.minecraft.entity.player.PlayerEntity player, Direction facing) {
        if (facing.getAxis() == Direction.Axis.Y) {
            Direction horizontalFacing = player.getHorizontalFacing();
            return horizontalFacing.getAxis() == Direction.Axis.Y ? Direction.NORTH : horizontalFacing;
        }

        return Direction.UP;
    }

    private static Direction normalizeDrawingUpDirection(Direction facing, Direction drawingUpDirection, Direction fallbackHorizontalDirection) {
        if (drawingUpDirection != null && drawingUpDirection.getAxis() != facing.getAxis()) {
            return drawingUpDirection;
        }

        if (facing.getAxis() == Direction.Axis.Y) {
            return fallbackHorizontalDirection == null || fallbackHorizontalDirection.getAxis() == Direction.Axis.Y
                ? Direction.NORTH
                : fallbackHorizontalDirection;
        }

        return Direction.UP;
    }

    private static final class PendingDrawing {
        private final Direction drawingUpDirection;
        private final int[] drawing;
        private int ticksLeft = PENDING_DRAWING_TICKS;

        private PendingDrawing(Direction drawingUpDirection, int[] drawing) {
            this.drawingUpDirection = drawingUpDirection;
            this.drawing = Arrays.copyOf(drawing, drawing.length);
        }
    }
}
