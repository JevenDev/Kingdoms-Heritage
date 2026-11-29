package com.jvn.kingdomsheritage.mixin;

import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.vlogf.respawnpoints.client.RespawnScope", remap = false)
public abstract class RespawnPointsScope {
    @Inject(method = "filter", at = @At("RETURN"), cancellable = true, require = 0)
    private static void keepHomelandVisible(List<Object> entries, String dimension, CallbackInfoReturnable<List<Object>> callback) {
        var visible = callback.getReturnValue();
        if (visible.size() == entries.size()) return;
        for (var entry : entries) {
            if (entry instanceof RespawnPointsEntry point && "spawn".equals(point.heritage$respawnEntryId())
                    && !visible.contains(entry)) {
                var withHomeland = new ArrayList<>(visible);
                withHomeland.add(entry);
                callback.setReturnValue(withHomeland);
                return;
            }
        }
    }
}
