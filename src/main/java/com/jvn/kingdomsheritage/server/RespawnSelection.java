package com.jvn.kingdomsheritage.server;

import com.jvn.kingdomsheritage.HeritageConfig;
import com.jvn.kingdomsheritage.network.HeritageNetwork;
import com.jvn.kingdomsheritage.network.HeritageNetwork.RespawnChoice;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class RespawnSelection {
    private record Override(ServerPlayer player, DimensionTransition destination) {}
    private static final ThreadLocal<Override> DESTINATION = new ThreadLocal<>();

    private RespawnSelection() {}

    public static void handle(ServerPlayer player, RespawnChoice choice) {
        if (!player.isDeadOrDying() || player.wonGame || player.server.isHardcore() || !player.connection.isAcceptingMessages()
                || !NetworkRegistry.hasChannel(player.connection, HeritageNetwork.RespawnOptions.TYPE.id())) return;

        var homeland = homeland(player);
        var original = HeritageConfig.HOMELAND_RESPAWN.get() ? homeland : null;
        var saved = saved(player, homeland);
        if (choice == RespawnChoice.LIST) {
            sendOptions(player, original, saved, false);
            return;
        }
        if (choice == RespawnChoice.SAVED) {
            // keepInventory resolves the vanilla spawn without spending an anchor charge
            if (saved == null || player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING).missingRespawnBlock()) {
                sendOptions(player, original, null, true);
                return;
            }
            respawn(player);
            return;
        }

        DimensionTransition target;
        if (choice == RespawnChoice.WORLD) {
            target = new DimensionTransition(player.server.overworld(), player, DimensionTransition.DO_NOTHING);
        } else {
            var level = original == null ? null : player.server.getLevel(original.dimension());
            if (level == null || !SpawnResolver.safe(level, original.pos())) {
                sendOptions(player, null, saved, true);
                return;
            }
            float yaw = SelectionManager.state(player).getFloat("yaw");
            target = new DimensionTransition(level, Vec3.atBottomCenterOf(original.pos()), Vec3.ZERO, yaw, 0, DimensionTransition.DO_NOTHING);
        }

        var previous = DESTINATION.get();
        DESTINATION.set(new Override(player, target));
        try {
            respawn(player);
        } finally {
            if (previous == null) DESTINATION.remove();
            else DESTINATION.set(previous);
        }
    }

    public static DimensionTransition destination(ServerPlayer player) {
        var override = DESTINATION.get();
        return override != null && override.player == player ? override.destination : null;
    }

    private static void respawn(ServerPlayer player) {
        player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
    }

    private static void sendOptions(ServerPlayer player, GlobalPos original, GlobalPos saved, boolean rejected) {
        var world = GlobalPos.of(Level.OVERWORLD, player.server.overworld().getSharedSpawnPos());
        PacketDistributor.sendToPlayer(player, new HeritageNetwork.RespawnOptions(world, original, saved, rejected));
    }

    private static GlobalPos homeland(ServerPlayer player) {
        var state = SelectionManager.state(player);
        if (!state.getBoolean("complete") || !state.contains("homeland", Tag.TAG_LONG)) return null;
        var id = ResourceLocation.tryParse(state.getString("homeland_dimension"));
        if (id == null) return null;
        return available(player, ResourceKey.create(Registries.DIMENSION, id), BlockPos.of(state.getLong("homeland")));
    }

    private static GlobalPos saved(ServerPlayer player, GlobalPos homeland) {
        var saved = available(player, player.getRespawnDimension(), player.getRespawnPosition());
        // Heritage initializes the vanilla slot to the homeland before the player binds a spawn
        return player.isRespawnForced() && Objects.equals(saved, homeland) ? null : saved;
    }

    private static GlobalPos available(ServerPlayer player, ResourceKey<Level> dimension, BlockPos position) {
        if (position == null) return null;
        var level = player.server.getLevel(dimension);
        return level != null && level.isInWorldBounds(position) && level.getWorldBorder().isWithinBounds(position)
                ? GlobalPos.of(dimension, position) : null;
    }
}
