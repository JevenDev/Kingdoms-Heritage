package com.jvn.kingdomsheritage.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StructureCheck.class)
public interface StoredStructureStarts {
    @Accessor("loadedChunks")
    Long2ObjectMap<Object2IntMap<Structure>> kingdomsheritage$knownStarts();

    @Invoker("tryLoadFromStorage")
    StructureCheckResult kingdomsheritage$readStarts(ChunkPos pos, Structure target, boolean skipReferenced, long chunkKey);
}
