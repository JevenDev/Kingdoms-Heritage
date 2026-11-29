package com.jvn.kingdomsheritage.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "com.vlogf.respawnpoints.model.RespawnEntry", remap = false)
public interface RespawnPointsEntry {
    @Invoker("id")
    String heritage$respawnEntryId();
}
