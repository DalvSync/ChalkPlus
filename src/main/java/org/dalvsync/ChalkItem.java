package org.dalvsync;

import net.minecraft.block.BlockState;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

public class ChalkItem extends Item {
    private final ChalkMarkBlock markBlock;
    private final DyeColor color;
    private final boolean glowing;
    private final boolean waxed;

    public ChalkItem(ChalkMarkBlock markBlock, DyeColor color, boolean glowing, boolean waxed, Settings settings) {
        super(settings);
        this.markBlock = markBlock;
        this.color = color;
        this.glowing = glowing;
        this.waxed = waxed;
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        BlockPos supportPos = context.getBlockPos();
        Direction side = context.getSide();
        BlockState supportState = world.getBlockState(supportPos);

        if (!supportState.isSideSolidFullSquare(world, supportPos, side)) {
            return ActionResult.FAIL;
        }

        BlockPos markPos = supportPos.offset(side);
        BlockState replacedState = world.getBlockState(markPos);
        FluidState fluidState = replacedState.getFluidState();
        boolean hasFluid = !fluidState.isEmpty();
        boolean isWater = fluidState.getFluid() == Fluids.WATER || fluidState.getFluid() == Fluids.FLOWING_WATER;

        if (!replacedState.getMaterial().isReplaceable() && !hasFluid) {
            return ActionResult.FAIL;
        }

        if (hasFluid && !(this.waxed && isWater)) {
            return ActionResult.FAIL;
        }

        BlockState placementState = this.markBlock.getDefaultState()
            .with(ChalkMarkBlock.FACING, side)
            .with(ChalkMarkBlock.SYMBOL, ChalkSymbol.DOT)
            .with(ChalkMarkBlock.GLOWING, this.glowing)
            .with(ChalkMarkBlock.WAXED, this.waxed)
            .with(ChalkMarkBlock.WATERLOGGED, this.waxed && isWater);

        if (!this.markBlock.canPlaceAt(placementState, world, markPos)) {
            return ActionResult.FAIL;
        }

        if (!world.isClient) {
            world.setBlockState(markPos, placementState, 3);

            ItemStack stack = context.getStack();
            if (context.getPlayer() != null && !context.getPlayer().abilities.creativeMode) {
                Hand hand = context.getHand();
                stack.damage(1, context.getPlayer(), player -> player.sendToolBreakStatus(hand));
            }

            BlockSoundGroup soundGroup = placementState.getSoundGroup();
            world.playSound(
                null,
                markPos,
                soundGroup.getPlaceSound(),
                SoundCategory.BLOCKS,
                (soundGroup.getVolume() + 1.0F) * 0.5F,
                soundGroup.getPitch() * 0.8F
            );
        }

        return ActionResult.success(world.isClient);
    }

    public DyeColor getColor() {
        return this.color;
    }

    public int getTintColor() {
        return this.color.getFireworkColor();
    }

    public boolean isGlowing() {
        return this.glowing;
    }

    public boolean isWaxed() {
        return this.waxed;
    }

    public ChalkMarkBlock getMarkBlock() {
        return this.markBlock;
    }
}
