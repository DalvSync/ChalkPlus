package org.dalvsync.client;

import org.dalvsync.ChalkItem;
import org.dalvsync.ChalkMarkBlock;
import org.dalvsync.ChalkPlus;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendereregistry.v1.BlockEntityRendererRegistry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.item.Item;

public class ChalkPlusClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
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
    }
}
