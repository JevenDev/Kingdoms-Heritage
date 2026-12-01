package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.server.RespawnSelection;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.portal.DimensionTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
public abstract class RespawnDestination {
    @WrapOperation(method = "respawn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;findRespawnPositionAndUseSpawnBlock"
                    + "(ZLnet/minecraft/world/level/portal/DimensionTransition$PostDimensionTransition;)Lnet/minecraft/world/level/portal/DimensionTransition;"))
    private DimensionTransition chooseDestination(ServerPlayer player, boolean keepInventory,
                                                  DimensionTransition.PostDimensionTransition after, Operation<DimensionTransition> original) {
        // vanilla's resolver can consume an anchor before the respawn position event fires
        var destination = keepInventory ? null : RespawnSelection.destination(player, after);
        return destination == null ? original.call(player, keepInventory, after) : destination;
    }
}
