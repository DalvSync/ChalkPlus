package org.dalvsync;

import java.util.UUID;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldAccess;

public final class ChalkAdvancements {
    private static final String CRITERION = "trigger";
    private static final double WASH_OBSERVE_DISTANCE_SQUARED = 32.0D * 32.0D;

    private ChalkAdvancements() {
    }

    public static void grantMarkPlaced(ServerPlayerEntity player, ChalkItem chalk) {
        grant(player, "first_mark");

        if (chalk.isGlowing()) {
            grant(player, "glowing_mark");
        }

        if (chalk.isWaxed()) {
            grant(player, "waxed_mark");
        }
    }

    public static void grantWashedAway(WorldAccess world, BlockPos pos) {
        if (world instanceof ServerWorld) {
            grantWashedAway((ServerWorld) world, pos);
        }
    }

    public static void grantWashedAway(ServerWorld world, BlockPos pos) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (!(blockEntity instanceof ChalkMarkBlockEntity)) {
            return;
        }

        UUID ownerUuid = ((ChalkMarkBlockEntity) blockEntity).getOwnerUuid();
        if (ownerUuid == null) {
            return;
        }

        Vec3d center = Vec3d.ofCenter(pos);
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (ownerUuid.equals(player.getUuid()) && player.squaredDistanceTo(center) <= WASH_OBSERVE_DISTANCE_SQUARED) {
                grant(player, "watched_wash_away");
            }
        }
    }

    public static void grant(ServerPlayerEntity player, String path) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }

        grant(server, player, "root");
        grant(server, player, path);
    }

    private static void grant(MinecraftServer server, ServerPlayerEntity player, String path) {
        AdvancementEntry advancement = server.getAdvancementLoader().get(ChalkPlus.id(path));
        if (advancement != null) {
            player.getAdvancementTracker().grantCriterion(advancement, CRITERION);
        }
    }
}
