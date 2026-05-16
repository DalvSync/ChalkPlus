package org.dalvsync.client;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Matrix3f;
import net.minecraft.util.math.Matrix4f;
import net.minecraft.util.math.Direction;
import org.dalvsync.ChalkMarkBlock;
import org.dalvsync.ChalkMarkBlockEntity;

public class ChalkMarkBlockEntityRenderer extends BlockEntityRenderer<ChalkMarkBlockEntity> {
    private static final int FULL_BRIGHT = LightmapTextureManager.pack(15, 15);
    private static final double OFFSET = 0.004D;
    private static final Identifier PIXEL_TEXTURE = new Identifier("minecraft", "textures/block/white_concrete.png");

    public ChalkMarkBlockEntityRenderer(BlockEntityRenderDispatcher dispatcher) {
        super(dispatcher);
    }

    @Override
    public void render(
        ChalkMarkBlockEntity blockEntity,
        float tickDelta,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light,
        int overlay
    ) {
        BlockState state = blockEntity.getCachedState();
        if (!(state.getBlock() instanceof ChalkMarkBlock)) {
            return;
        }

        if (state.get(ChalkMarkBlock.CUSTOM)) {
            this.renderCustomDrawing(blockEntity, state, matrices, vertexConsumers, light);
            return;
        }

        if (!state.get(ChalkMarkBlock.GLOWING)) {
            return;
        }

        Direction facing = state.get(ChalkMarkBlock.FACING);
        int tint = ((ChalkMarkBlock) state.getBlock()).getTintColor();
        float red = ((tint >> 16) & 255) / 255.0F;
        float green = ((tint >> 8) & 255) / 255.0F;
        float blue = (tint & 255) / 255.0F;

        matrices.push();
        matrices.translate(
            facing.getOffsetX() * OFFSET,
            facing.getOffsetY() * OFFSET,
            facing.getOffsetZ() * OFFSET
        );

        BlockState modelState = state.with(ChalkMarkBlock.GLOWING, false);
        BlockRenderManager blockRenderManager = MinecraftClient.getInstance().getBlockRenderManager();
        BakedModel model = blockRenderManager.getModel(modelState);
        VertexConsumer vertexConsumer = vertexConsumers.getBuffer(RenderLayer.getCutout());
        blockRenderManager.getModelRenderer().render(
            matrices.peek(),
            vertexConsumer,
            modelState,
            model,
            red,
            green,
            blue,
            FULL_BRIGHT,
            OverlayTexture.DEFAULT_UV
        );
        matrices.pop();
    }

    private void renderCustomDrawing(
        ChalkMarkBlockEntity blockEntity,
        BlockState state,
        MatrixStack matrices,
        VertexConsumerProvider vertexConsumers,
        int light
    ) {
        int[] drawing = blockEntity.getDrawing();
        if (!blockEntity.hasDrawing()) {
            return;
        }

        int drawingLight = this.getDrawingLight(blockEntity, state, light);

        VertexConsumer vertexConsumer = vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(PIXEL_TEXTURE));
        MatrixStack.Entry entry = matrices.peek();
        Direction facing = state.get(ChalkMarkBlock.FACING);
        Direction drawingUpDirection = normalizeDrawingUpDirection(facing, blockEntity.getDrawingUpDirection());

        for (int row = 0; row < ChalkMarkBlockEntity.DRAWING_SIZE; row++) {
            for (int column = 0; column < ChalkMarkBlockEntity.DRAWING_SIZE; column++) {
                int index = row * ChalkMarkBlockEntity.DRAWING_SIZE + column;
                int pixel = drawing[index];
                if (ChalkMarkBlockEntity.hasPixelColor(pixel)) {
                    int color = ChalkMarkBlockEntity.getPixelColor(pixel);
                    int red = (color >> 16) & 255;
                    int green = (color >> 8) & 255;
                    int blue = color & 255;
                    int pixelLight = ChalkMarkBlockEntity.isPixelGlowing(pixel) ? FULL_BRIGHT : drawingLight;
                    this.renderPixel(vertexConsumer, entry, facing, drawingUpDirection, row, column, red, green, blue, pixelLight);
                }
            }
        }
    }

    private void renderPixel(
        VertexConsumer vertexConsumer,
        MatrixStack.Entry entry,
        Direction facing,
        Direction drawingUpDirection,
        int row,
        int column,
        int red,
        int green,
        int blue,
        int light
    ) {
        float u0 = column / (float) ChalkMarkBlockEntity.DRAWING_SIZE;
        float u1 = (column + 1) / (float) ChalkMarkBlockEntity.DRAWING_SIZE;
        float v0 = row / (float) ChalkMarkBlockEntity.DRAWING_SIZE;
        float v1 = (row + 1) / (float) ChalkMarkBlockEntity.DRAWING_SIZE;
        float offset = (float) OFFSET;
        Direction rightDirection = getRightDirection(facing, drawingUpDirection);
        Direction downDirection = drawingUpDirection.getOpposite();

        Point topLeft = getPoint(facing, rightDirection, downDirection, u0, v0, offset);
        Point topRight = getPoint(facing, rightDirection, downDirection, u1, v0, offset);
        Point bottomRight = getPoint(facing, rightDirection, downDirection, u1, v1, offset);
        Point bottomLeft = getPoint(facing, rightDirection, downDirection, u0, v1, offset);

        this.drawQuad(
            vertexConsumer,
            entry,
            topLeft.x,
            topLeft.y,
            topLeft.z,
            topRight.x,
            topRight.y,
            topRight.z,
            bottomRight.x,
            bottomRight.y,
            bottomRight.z,
            bottomLeft.x,
            bottomLeft.y,
            bottomLeft.z,
            red,
            green,
            blue,
            light,
            facing.getOffsetX(),
            facing.getOffsetY(),
            facing.getOffsetZ()
        );
    }

    private int getDrawingLight(ChalkMarkBlockEntity blockEntity, BlockState state, int fallbackLight) {
        if (blockEntity.getWorld() == null) {
            return fallbackLight;
        }

        Direction facing = state.get(ChalkMarkBlock.FACING);
        int markLight = WorldRenderer.getLightmapCoordinates(blockEntity.getWorld(), blockEntity.getPos());
        int supportLight = WorldRenderer.getLightmapCoordinates(blockEntity.getWorld(), blockEntity.getPos().offset(facing.getOpposite()));
        return maxLight(fallbackLight, maxLight(markLight, supportLight));
    }

    private static int maxLight(int first, int second) {
        int block = Math.max(
            LightmapTextureManager.getBlockLightCoordinates(first),
            LightmapTextureManager.getBlockLightCoordinates(second)
        );
        int sky = Math.max(
            LightmapTextureManager.getSkyLightCoordinates(first),
            LightmapTextureManager.getSkyLightCoordinates(second)
        );
        return LightmapTextureManager.pack(block, sky);
    }

    private static Direction normalizeDrawingUpDirection(Direction facing, Direction drawingUpDirection) {
        if (drawingUpDirection != null && drawingUpDirection.getAxis() != facing.getAxis()) {
            return drawingUpDirection;
        }

        return facing.getAxis() == Direction.Axis.Y ? Direction.NORTH : Direction.UP;
    }

    private static Direction getRightDirection(Direction facing, Direction drawingUpDirection) {
        if (facing.getAxis() == Direction.Axis.Y) {
            return rotateClockwise(drawingUpDirection);
        }

        return cross(facing.getOpposite(), drawingUpDirection);
    }

    private static Direction rotateClockwise(Direction direction) {
        switch (direction) {
            case NORTH:
                return Direction.EAST;
            case EAST:
                return Direction.SOUTH;
            case SOUTH:
                return Direction.WEST;
            case WEST:
            default:
                return Direction.NORTH;
        }
    }

    private static Direction cross(Direction first, Direction second) {
        int x = first.getOffsetY() * second.getOffsetZ() - first.getOffsetZ() * second.getOffsetY();
        int y = first.getOffsetZ() * second.getOffsetX() - first.getOffsetX() * second.getOffsetZ();
        int z = first.getOffsetX() * second.getOffsetY() - first.getOffsetY() * second.getOffsetX();
        return directionFromVector(x, y, z);
    }

    private static Direction directionFromVector(int x, int y, int z) {
        if (x > 0) {
            return Direction.EAST;
        }
        if (x < 0) {
            return Direction.WEST;
        }
        if (y > 0) {
            return Direction.UP;
        }
        if (y < 0) {
            return Direction.DOWN;
        }
        if (z > 0) {
            return Direction.SOUTH;
        }

        return Direction.NORTH;
    }

    private static Point getPoint(Direction facing, Direction rightDirection, Direction downDirection, float u, float v, float offset) {
        return new Point(
            getAxisCoordinate(facing, rightDirection, downDirection, u, v, offset, Direction.Axis.X),
            getAxisCoordinate(facing, rightDirection, downDirection, u, v, offset, Direction.Axis.Y),
            getAxisCoordinate(facing, rightDirection, downDirection, u, v, offset, Direction.Axis.Z)
        );
    }

    private static float getAxisCoordinate(
        Direction facing,
        Direction rightDirection,
        Direction downDirection,
        float u,
        float v,
        float offset,
        Direction.Axis axis
    ) {
        if (facing.getAxis() == axis) {
            return isPositiveFacing(facing) ? offset : 1.0F - offset;
        }

        return 0.5F
            + (u - 0.5F) * getComponent(rightDirection, axis)
            + (v - 0.5F) * getComponent(downDirection, axis);
    }

    private static boolean isPositiveFacing(Direction facing) {
        return facing == Direction.EAST || facing == Direction.UP || facing == Direction.SOUTH;
    }

    private static int getComponent(Direction direction, Direction.Axis axis) {
        switch (axis) {
            case X:
                return direction.getOffsetX();
            case Y:
                return direction.getOffsetY();
            case Z:
            default:
                return direction.getOffsetZ();
        }
    }

    private void drawDoubleSidedQuad(
        VertexConsumer vertexConsumer,
        MatrixStack.Entry entry,
        float x1,
        float y1,
        float z1,
        float x2,
        float y2,
        float z2,
        float x3,
        float y3,
        float z3,
        float x4,
        float y4,
        float z4,
        int red,
        int green,
        int blue,
        int light,
        float normalX,
        float normalY,
        float normalZ
    ) {
        this.drawQuad(vertexConsumer, entry, x1, y1, z1, x2, y2, z2, x3, y3, z3, x4, y4, z4, red, green, blue, light, normalX, normalY, normalZ);
        this.drawQuad(vertexConsumer, entry, x4, y4, z4, x3, y3, z3, x2, y2, z2, x1, y1, z1, red, green, blue, light, normalX, normalY, normalZ);
    }

    private void drawQuad(
        VertexConsumer vertexConsumer,
        MatrixStack.Entry entry,
        float x1,
        float y1,
        float z1,
        float x2,
        float y2,
        float z2,
        float x3,
        float y3,
        float z3,
        float x4,
        float y4,
        float z4,
        int red,
        int green,
        int blue,
        int light,
        float normalX,
        float normalY,
        float normalZ
    ) {
        Matrix4f model = entry.getModel();
        Matrix3f normal = entry.getNormal();
        this.vertex(vertexConsumer, model, normal, x1, y1, z1, red, green, blue, light, 0.0F, 1.0F, normalX, normalY, normalZ);
        this.vertex(vertexConsumer, model, normal, x2, y2, z2, red, green, blue, light, 1.0F, 1.0F, normalX, normalY, normalZ);
        this.vertex(vertexConsumer, model, normal, x3, y3, z3, red, green, blue, light, 1.0F, 0.0F, normalX, normalY, normalZ);
        this.vertex(vertexConsumer, model, normal, x4, y4, z4, red, green, blue, light, 0.0F, 0.0F, normalX, normalY, normalZ);
    }

    private void vertex(
        VertexConsumer vertexConsumer,
        Matrix4f model,
        Matrix3f normal,
        float x,
        float y,
        float z,
        int red,
        int green,
        int blue,
        int light,
        float textureU,
        float textureV,
        float normalX,
        float normalY,
        float normalZ
    ) {
        vertexConsumer.vertex(model, x, y, z)
            .color(red, green, blue, 255)
            .texture(textureU, textureV)
            .overlay(OverlayTexture.DEFAULT_UV)
            .light(light)
            .normal(normal, normalX, normalY, normalZ)
            .next();
    }

    private static final class Point {
        private final float x;
        private final float y;
        private final float z;

        private Point(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }
}
