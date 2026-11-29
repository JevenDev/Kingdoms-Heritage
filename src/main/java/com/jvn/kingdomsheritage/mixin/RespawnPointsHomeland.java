package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.server.SelectionManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Pseudo
@Mixin(targets = "com.vlogf.respawnpoints.server.DeathManager", remap = false)
public abstract class RespawnPointsHomeland {
    private static final String ENTRY = "Lcom/vlogf/respawnpoints/model/RespawnEntry;<init>(Ljava/lang/String;"
            + "Lcom/vlogf/respawnpoints/model/RespawnPointsType;Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;"
            + "Lnet/minecraft/core/BlockPos;ZI";

    @ModifyArgs(method = "buildEntries", at = @At(value = "INVOKE", target = ENTRY + ")V"), require = 0)
    private static void offerHomelandWithoutCooldown(Args entry, @Local(argsOnly = true) ServerPlayer player) {
        setHomeland(entry, player);
    }

    @ModifyArgs(method = "buildEntries", at = @At(value = "INVOKE", target = ENTRY + "I)V"), require = 0)
    private static void offerHomelandWithCooldown(Args entry, @Local(argsOnly = true) ServerPlayer player) {
        setHomeland(entry, player);
    }

    private static void setHomeland(Args entry, ServerPlayer player) {
        if (!"spawn".equals(entry.get(0))) return;
        var homeland = SelectionManager.homelandRespawn(player);
        if (homeland == null) return;
        String name = entry.get(2);
        if (name.isEmpty()) {
            entry.set(2, Component.translatableWithFallback("screen.kingdomsheritage.homeland_respawn", "Homeland").getString());
        }
        entry.set(5, homeland.dimension().location().toString());
        entry.set(6, homeland.pos());
    }

    @WrapOperation(method = "resolveTarget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;adjustSpawnLocation(Lnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;"), require = 0)
    private static BlockPos keepHomelandPosition(ServerPlayer player, ServerLevel level, BlockPos position,
                                                 Operation<BlockPos> original) {
        var homeland = SelectionManager.homelandRespawn(player);
        // the shared spawn search can move a selected cave or structure spawn to the surface
        if (homeland != null && homeland.dimension().equals(level.dimension()) && homeland.pos().equals(position)) {
            return position;
        }
        return original.call(player, level, position);
    }
}
