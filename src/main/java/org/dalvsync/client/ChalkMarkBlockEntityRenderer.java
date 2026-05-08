package org.dalvsync.client;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Direction;
import org.dalvsync.ChalkMarkBlock;
import org.dalvsync.ChalkMarkBlockEntity;

public class ChalkMarkBlockEntityRenderer extends BlockEntityRenderer<ChalkMarkBlockEntity> {
    private static final int FULL_BRIGHT = LightmapTextureManager.pack(15, 15);
    private static final double OFFSET = 0.001D;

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
        if (!(state.getBlock() instanceof ChalkMarkBlock) || !state.get(ChalkMarkBlock.GLOWING)) {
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
}
