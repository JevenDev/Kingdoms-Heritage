package com.jvn.kingdomsheritage.server;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidStructure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.neoforged.fml.loading.LoadingModList;

public final class SpawnSearchChecks {
    public static void main(String[] args) {
        // placement codecs bootstrap registries, even in these standalone checks
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        checkRandomBorder();
        checkStructureBorder();
        checkStructureAvailability();
        checkStructureExpansion();
        for (int radius : new int[]{16, 31, 32, 35, 257}) {
            checkBroadGrid(radius);
            checkBiomeCells(new BlockPos(-19, 64, 2), radius);
        }
    }

    private static void checkRandomBorder() {
        var origin = new BlockPos(-18, 65, 21);
        var border = new WorldBorder();
        border.setCenter(-17.25, 22.5);
        border.setSize(4);
        var random = RandomSource.create(431);
        var positions = new HashSet<BlockPos>();
        for (int i = 0; i < 256; i++) {
            var pos = SpawnResolver.randomColumn(origin, 2000, border, random);
            if (!border.isWithinBounds(pos.getX() + 0.2, pos.getZ() + 0.2)
                    || !border.isWithinBounds(pos.getX() + 0.8, pos.getZ() + 0.8)) {
                throw new AssertionError("Sample outside the playable border " + pos);
            }
            positions.add(pos);
        }
        if (positions.size() != 9) throw new AssertionError("Incomplete border coverage " + positions);
    }

    private static void checkStructureAvailability() {
        var biomes = VanillaRegistries.createLookup().lookupOrThrow(Registries.BIOME);
        var desert = biomes.getOrThrow(Biomes.DESERT);
        var plains = biomes.getOrThrow(Biomes.PLAINS);
        Holder<Structure> target = Holder.direct(new DesertPyramidStructure(new Structure.StructureSettings(HolderSet.direct(desert))));
        Holder<Structure> other = Holder.direct(new DesertPyramidStructure(new Structure.StructureSettings(HolderSet.direct(plains))));
        var placement = new RandomSpreadStructurePlacement(8, 2, RandomSpreadType.LINEAR, 4253);
        var mixed = Holder.direct(new StructureSet(List.of(StructureSet.entry(target), StructureSet.entry(other)), placement));
        var targets = HolderSet.direct(target);
        if (!SpawnAvailability.hasStructurePlacement(List.of(mixed), Set.of(desert), targets)) throw new AssertionError("Missing valid placement");
        if (SpawnAvailability.hasStructurePlacement(List.of(mixed), Set.of(plains), targets)) throw new AssertionError("Used a sibling structure's biome");
        if (SpawnAvailability.hasStructurePlacement(List.of(), Set.of(desert), targets)) throw new AssertionError("Accepted a missing structure set");
    }

    private static void checkStructureBorder() {
        var border = new WorldBorder();
        border.setCenter(-32, 16);
        border.setSize(32);
        var origin = new BlockPos(-44, 68, 12);
        if (StructureSearchCursor.searchableRadius(origin, border, 100000) != 35) throw new AssertionError("Missed the far border corner");
        if (StructureSearchCursor.searchableRadius(origin, border, 17) != 17) throw new AssertionError("Expanded an explicit radius");
        border.lerpSizeBetween(32, 1024, 60000);
        if (StructureSearchCursor.searchableRadius(origin, border, 400) != 400) throw new AssertionError("Clipped an expanding border");
    }

    private static void checkStructureExpansion() {
        var origin = new BlockPos(-317, 64, 191);
        int radius = 2400;
        long seed = 740103;
        var placement = new RandomSpreadStructurePlacement(8, 2, RandomSpreadType.LINEAR, 4253);
        var group = new StructureSearchCursor.Group(placement, List.of());
        var cursor = new StructureSearchCursor(seed, origin, 601, radius, List.of(group), List.of());
        var found = new HashSet<ChunkPos>();
        for (var candidate = cursor.next(); candidate != null; candidate = cursor.next()) {
            if (cursor.includes(candidate) && !found.add(candidate.chunk())) {
                throw new AssertionError("Repeated placement across radius expansions " + candidate.chunk());
            }
        }
        var expected = new HashSet<ChunkPos>();
        for (int x = (origin.getX() - radius) >> 4; x <= (origin.getX() + radius) >> 4; x++) {
            for (int z = (origin.getZ() - radius) >> 4; z <= (origin.getZ() + radius) >> 4; z++) {
                var pos = placement.getPotentialStructureChunk(seed, x, z);
                if (pos.x != x || pos.z != z) continue;
                var locate = placement.getLocatePos(pos);
                if (Math.hypot(locate.getX() - origin.getX(), locate.getZ() - origin.getZ()) <= radius) expected.add(pos);
            }
        }
        if (expected.size() <= 512 || !found.equals(expected)) throw new AssertionError("Incomplete structure search radius");
    }

    private static void checkBroadGrid(int radius) {
        var found = new HashSet<BlockPos>();
        new BiomeSearchCursor(radius).forEachRemaining(pos -> {
            if (!found.add(pos)) throw new AssertionError("Repeated broad probe " + pos);
        });
        var expected = new HashSet<BlockPos>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x % 32 == 0 && z % 32 == 0 && x * x + z * z <= radius * radius) expected.add(new BlockPos(x, 0, z));
            }
        }
        if (!found.equals(expected)) throw new AssertionError("Incomplete broad grid at radius " + radius);
    }

    private static void checkBiomeCells(BlockPos origin, int radius) {
        var cells = new HashSet<BlockPos>();
        BiomeSearchCursor.cells(radius).forEachRemaining(offset -> {
            var sample = origin.offset(offset);
            if (!cells.add(new BlockPos(QuartPos.fromBlock(sample.getX()), 0, QuartPos.fromBlock(sample.getZ())))) {
                throw new AssertionError("Repeated noise cell " + sample);
            }
        });
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) continue;
                int x = QuartPos.fromBlock(origin.getX() + dx - 2);
                int z = QuartPos.fromBlock(origin.getZ() + dz - 2);
                for (int i = x; i <= x + 1; i++) {
                    for (int j = z; j <= z + 1; j++) {
                        if (!cells.contains(new BlockPos(i, 0, j))) throw new AssertionError("Missing biome cell " + i + ", " + j);
                    }
                }
            }
        }
    }
}
