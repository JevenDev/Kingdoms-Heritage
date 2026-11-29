package com.jvn.kingdomsheritage.server;

import com.jvn.kingdomsheritage.KingdomsHeritage;
import com.jvn.kingdomsheritage.data.HeritageCatalog;
import com.jvn.kingdomsheritage.data.HeritageException;
import com.jvn.kingdomsheritage.data.SpawnDefinition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

final class SpawnAvailability {
    private static final Set<String> BUNDLED = Set.of("default", "random", "village", "plains", "settler", "frontiersman", "wanderer");
    private final Map<ResourceLocation, List<SpawnDefinition>> destinations = new HashMap<>();
    private long revision = -1;

    void refresh(MinecraftServer server) {
        if (revision == HeritageCatalog.revision()) return;
        destinations.clear();
        for (var spawn : HeritageCatalog.spawns().values()) {
            if (!bundled(spawn)) continue;
            var supported = new ArrayList<SpawnDefinition>();
            for (var entry : spawn.destinations()) {
                try {
                    validate(server, entry);
                    supported.add(entry);
                } catch (HeritageException error) {
                    KingdomsHeritage.LOGGER.debug("Skipping destination for {}: {}", spawn.id(), error.getMessage());
                }
            }
            destinations.put(spawn.id(), List.copyOf(supported));
        }
        revision = HeritageCatalog.revision();
    }

    private static boolean bundled(SpawnDefinition spawn) {
        return spawn.id().getNamespace().equals(KingdomsHeritage.MOD_ID) && BUNDLED.contains(spawn.id().getPath());
    }

    boolean supports(SpawnDefinition spawn) {
        var entries = destinations.get(spawn.id());
        return entries == null || !entries.isEmpty();
    }

    SpawnDefinition choose(SpawnDefinition spawn, RandomSource random) {
        var entries = destinations.get(spawn.id());
        if (entries == null) return spawn.choose(random);
        if (entries.isEmpty()) throw new HeritageException("spawn_unavailable", "This world cannot generate that starting location.");
        return entries.size() == 1 ? entries.getFirst() : entries.get(random.nextInt(entries.size()));
    }

    static ServerLevel validate(MinecraftServer server, SpawnDefinition spawn) {
        var level = server.getLevel(ResourceKey.create(Registries.DIMENSION, spawn.dimension()));
        if (level == null) throw new HeritageException("dimension", "Dimension is unavailable: %s", spawn.dimension().toString());
        if (spawn.kind() == SpawnDefinition.Kind.BIOME) {
            var targets = SpawnResolver.validateBiome(level, spawn);
            var biomes = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
            if (bundled(spawn) && targets.stream().noneMatch(biomes::contains)) {
                throw new HeritageException("biome_unavailable", "The biome source in %s does not generate %s", spawn.dimension().toString(), spawn.target().toString());
            }
        } else if (spawn.kind() == SpawnDefinition.Kind.STRUCTURE) {
            if (!server.getWorldData().worldGenOptions().generateStructures()) {
                throw new HeritageException("structures_disabled", "Structure generation is disabled in this world");
            }
            var targets = StructureSpawnResolver.targets(level, spawn);
            var source = level.getChunkSource();
            if (bundled(spawn) && !hasStructurePlacement(source.getGeneratorState().possibleStructureSets(),
                    source.getGenerator().getBiomeSource().possibleBiomes(), targets)) {
                throw new HeritageException("structure_placement", "No supported structure placements are available for this target in this dimension");
            }
        } else if (spawn.kind() == SpawnDefinition.Kind.FIXED
                && (spawn.y() <= level.getMinBuildHeight() || (long) spawn.y() + 2 > level.getMaxBuildHeight())) {
            throw new HeritageException("fixed_bounds", "Fixed position is outside the playable bounds");
        }
        return level;
    }

    static boolean hasStructurePlacement(List<Holder<StructureSet>> sets, Set<Holder<Biome>> biomes, HolderSet<Structure> targets) {
        // asking for placements directly can start stronghold ring searches
        return sets.stream()
                .map(set -> set.value())
                .filter(set -> !(set.placement() instanceof ConcentricRingsStructurePlacement rings) || rings.count() > 0)
                .flatMap(set -> set.structures().stream())
                .map(entry -> entry.structure())
                .anyMatch(structure -> targets.contains(structure) && structure.value().biomes().stream().anyMatch(biomes::contains));
    }
}
