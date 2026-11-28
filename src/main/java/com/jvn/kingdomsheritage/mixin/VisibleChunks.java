package com.jvn.kingdomsheritage.mixin;

import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChunkMap.class)
public interface VisibleChunks {
    @Invoker("getChunks")
    Iterable<ChunkHolder> kingdomsheritage$visibleChunks();
}
