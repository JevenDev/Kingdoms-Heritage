package com.jvn.kingdomsheritage.compat;

import com.jvn.kingdomsheritage.KingdomsHeritage;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.fml.ModList;

public final class LimitedStructuresCompat {
    private LimitedStructuresCompat() {}

    public static Set<Structure> existingOnly(ServerLevel level, HolderSet<Structure> targets) {
        if (!ModList.get().isLoaded("limited_structures") || Access.INSTANCE == null) return Set.of();
        // custom generators can create starts outside the generation hook that enforces the quota
        var generator = level.getChunkSource().getGenerator().getClass();
        if (generator != NoiseBasedChunkGenerator.class && generator != FlatLevelSource.class) return Set.of();
        var access = Access.INSTANCE;
        var data = level.getDataStorage().get(access.factory(), "one_time_structures");
        if (!access.canGenerate().getDeclaringClass().isInstance(data)) return Set.of();
        var limited = new HashSet<Structure>();
        try {
            for (var target : targets) {
                var key = target.unwrapKey();
                if (key.isPresent() && Boolean.FALSE.equals(access.canGenerate().invoke(data, key.get().location(), level.registryAccess()))) {
                    limited.add(target.value());
                }
            }
            return Set.copyOf(limited);
        } catch (ReflectiveOperationException error) {
            KingdomsHeritage.LOGGER.warn("Could not read structure generation limits, using normal placement search", error);
            return Set.of();
        }
    }

    private record Access(SavedData.Factory<?> factory, Method canGenerate) {
        private static final Access INSTANCE = find();

        private static Access find() {
            try {
                var type = Class.forName("io.github.catomon.limitedstructures.util.LimitedStructures");
                return new Access((SavedData.Factory<?>) type.getField("FACTORY").get(null),
                        type.getMethod("canGenerate", ResourceLocation.class, RegistryAccess.class));
            } catch (ReflectiveOperationException | ClassCastException error) {
                KingdomsHeritage.LOGGER.warn("Unsupported Limited Structures API, using normal placement search", error);
                return null;
            }
        }
    }
}
