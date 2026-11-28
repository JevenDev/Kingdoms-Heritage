package com.jvn.kingdomsheritage.server;

import com.google.common.collect.AbstractIterator;
import com.google.common.collect.Iterators;
import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;

final class BiomeSearchCursor extends AbstractIterator<BlockPos> {
    private static final int SPACING = 32;
    static final int CELL_MARGIN = 5;
    private static final int COARSE_STEP = 8;
    private static final int FINE_COLUMNS = 3;
    private final Iterator<BlockPos> coarse;
    private final Iterator<BlockPos> fine;
    private int remainingFine;

    BiomeSearchCursor(int radius) {
        coarse = grid(radius, SPACING * COARSE_STEP);
        fine = grid(radius, SPACING);
    }

    static Iterator<BlockPos> cells(int radius) {
        // biome zoom can assign an in-radius block to a noise cell across the boundary
        return grid(radius + 8, QuartPos.toBlock(1));
    }

    private static Iterator<BlockPos> grid(int radius, int spacing) {
        var positions = BlockPos.spiralAround(BlockPos.ZERO, radius / spacing, Direction.EAST, Direction.SOUTH);
        var inside = Iterators.filter(positions.iterator(), pos ->
                withinRadius((long) pos.getX() * spacing, (long) pos.getZ() * spacing, radius));
        return Iterators.transform(inside, pos -> pos.multiply(spacing));
    }

    static boolean withinRadius(long dx, long dz, int radius) {
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    @Override
    protected BlockPos computeNext() {
        // interleave distant probes with the full grid so small biome patches still get checked
        if (remainingFine == 0 && coarse.hasNext()) {
            remainingFine = FINE_COLUMNS;
            return coarse.next();
        }
        while (fine.hasNext()) {
            var position = fine.next();
            if (position.getX() % (SPACING * COARSE_STEP) == 0 && position.getZ() % (SPACING * COARSE_STEP) == 0) continue;
            if (remainingFine > 0) remainingFine--;
            return position;
        }
        if (coarse.hasNext()) return coarse.next();
        return endOfData();
    }
}
