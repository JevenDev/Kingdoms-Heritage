package com.jvn.kingdomsheritage.mixin;

import com.jvn.kingdomsheritage.compat.GrandTeleportCompat;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.RelativeMovement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.codex.gtaliketeleport.GtaLikeTeleportServer", remap = false)
public abstract class GrandTeleportTransition {
    @Inject(method = "tryDelayExternalTeleport(Lnet/minecraft/server/level/ServerPlayer;"
            + "Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FFZ)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void bypassHeritageTeleport(ServerPlayer player, ServerLevel level, double x, double y, double z,
                                               Set<RelativeMovement> relatives, float yaw, float pitch, boolean resetCamera,
                                               CallbackInfoReturnable<Boolean> callback) {
        if (GrandTeleportCompat.bypassing(player)) callback.setReturnValue(false);
    }
}
