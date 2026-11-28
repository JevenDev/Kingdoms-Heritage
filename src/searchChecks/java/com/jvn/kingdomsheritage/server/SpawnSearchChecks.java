package com.jvn.kingdomsheritage.server;

import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.border.WorldBorder;

public final class SpawnSearchChecks {
    public static void main(String[] args) {
        checkRandomBorder();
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
