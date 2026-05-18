package org.dalvsync;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.entity.BlockEntityType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Identifier;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;

public class ChalkPlus implements ModInitializer {
    public static final String MOD_ID = "chalkplus";
    public static final int CHALK_DURABILITY = 64;
    public static final Identifier CHALK_DRAW_SOUND_ID = id("draw_chalk");
    public static final SoundEvent CHALK_DRAW_SOUND = SoundEvent.of(CHALK_DRAW_SOUND_ID);
    private static final RegistryKey<ItemGroup> FUNCTIONAL_GROUP = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("minecraft", "colored_blocks"));
    private static final RegistryKey<ItemGroup> TOOLS_GROUP = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("minecraft", "tools"));

    public static final Map<DyeColor, ChalkMarkBlock> CHALK_MARK_BLOCKS = new EnumMap<>(DyeColor.class);
    public static final Map<DyeColor, ChalkItem> REGULAR_CHALKS = new EnumMap<>(DyeColor.class);
    public static final Map<DyeColor, ChalkItem> GLOWING_CHALKS = new EnumMap<>(DyeColor.class);
    public static final Map<DyeColor, ChalkItem> WAXED_CHALKS = new EnumMap<>(DyeColor.class);
    public static BlockEntityType<ChalkMarkBlockEntity> CHALK_MARK_BLOCK_ENTITY;

    private static final List<ChalkMarkBlock> ALL_MARK_BLOCKS = new ArrayList<>();
    private static final List<ChalkItem> ALL_CHALK_ITEMS = new ArrayList<>();

    @Override
    public void onInitialize() {
        Registry.register(Registries.SOUND_EVENT, CHALK_DRAW_SOUND_ID, CHALK_DRAW_SOUND);

        for (DyeColor color : DyeColor.values()) {
            String colorName = color.getName();
            ChalkMarkBlock markBlock = registerBlock(colorName + "_chalk_mark", new ChalkMarkBlock(color));
            CHALK_MARK_BLOCKS.put(color, markBlock);
            ALL_MARK_BLOCKS.add(markBlock);

            REGULAR_CHALKS.put(color, registerChalkItem(colorName + "_chalk", markBlock, color, false, false));
            GLOWING_CHALKS.put(color, registerChalkItem("glowing_" + colorName + "_chalk", markBlock, color, true, false));
            WAXED_CHALKS.put(color, registerChalkItem("waxed_" + colorName + "_chalk", markBlock, color, false, true));
        }

        CHALK_MARK_BLOCK_ENTITY = Registry.register(
            Registries.BLOCK_ENTITY_TYPE,
            id("chalk_mark"),
            FabricBlockEntityTypeBuilder.create(
                ChalkMarkBlockEntity::new,
                ALL_MARK_BLOCKS.toArray(new Block[0])
            ).build(null)
        );

        ItemGroupEvents.modifyEntriesEvent(FUNCTIONAL_GROUP).register(entries -> {
            for (ChalkItem item : ALL_CHALK_ITEMS) {
                entries.add(item);
            }
        });
        ItemGroupEvents.modifyEntriesEvent(TOOLS_GROUP).register(entries -> {
            for (ChalkItem item : ALL_CHALK_ITEMS) {
                entries.add(item);
            }
        });

        ChalkNetworking.registerServerReceivers();
    }

    public static Collection<ChalkMarkBlock> getAllMarkBlocks() {
        return Collections.unmodifiableList(ALL_MARK_BLOCKS);
    }

    public static Collection<ChalkItem> getAllChalkItems() {
        return Collections.unmodifiableList(ALL_CHALK_ITEMS);
    }

    private static ChalkItem registerChalkItem(String id, ChalkMarkBlock markBlock, DyeColor color, boolean glowing, boolean waxed) {
        ChalkItem item = new ChalkItem(
            markBlock,
            color,
            glowing,
            waxed,
            new Item.Settings().maxDamage(CHALK_DURABILITY)
        );
        ALL_CHALK_ITEMS.add(item);
        return Registry.register(Registries.ITEM, id(id), item);
    }

    private static ChalkMarkBlock registerBlock(String id, ChalkMarkBlock block) {
        return Registry.register(Registries.BLOCK, id(id), block);
    }

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }
}
