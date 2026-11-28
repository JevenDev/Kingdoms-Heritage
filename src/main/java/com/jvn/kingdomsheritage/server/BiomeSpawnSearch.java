package com.jvn.kingdomsheritage.server;

import com.jvn.kingdomsheritage.data.HeritageException;
import com.jvn.kingdomsheritage.mixin.VisibleChunks;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.status.ChunkStatus;

final class BiomeSpawnSearch implements AutoCloseable {
    private final BiomeSource source;
    private final Climate.Sampler sampler;
    private final BlockPos origin;
    private final HolderSet<Biome> targets;
    private final boolean predictable;
    private boolean exhausted;
    private boolean checkLoaded = true;
    private final int radius;
    private Iterator<ChunkHolder> visible;
    private final PriorityQueue<ChunkPos> loaded;
    private final Samples broad;
    private final Samples detailed;
    private int turn;
    private final double minX, maxX, minZ, maxZ;
    private CompletableFuture<BlockPos> pending;
    private volatile boolean closed;
    private Iterator<? extends BlockPos> result;

    BiomeSpawnSearch(ServerLevel level, HolderSet<Biome> targets, BlockPos origin, int radius) {
        source = level.getChunkSource().getGenerator().getBiomeSource();
        sampler = level.getChunkSource().randomState().sampler();
        this.origin = origin;
        this.targets = targets;
        predictable = source.possibleBiomes().stream().anyMatch(targets::contains);
        this.radius = radius;
        visible = ((VisibleChunks) level.getChunkSource().chunkMap).kingdomsheritage$visibleChunks().iterator();
        loaded = new PriorityQueue<>(Comparator.comparingDouble((ChunkPos pos) -> Mth.lengthSquared(
                        (double) pos.getMiddleBlockX() - origin.getX(), (double) pos.getMiddleBlockZ() - origin.getZ()))
                .thenComparingInt(pos -> pos.x).thenComparingInt(pos -> pos.z));
        int minY = level.getMinBuildHeight();
        int maxY = level.dimensionType().hasCeiling()
                ? Math.min(level.getMaxBuildHeight(), minY + level.dimensionType().logicalHeight()) - 1
                : level.getMaxBuildHeight() - 1;
        int y = Mth.clamp(origin.getY(), minY, maxY);
        broad = new Samples(new BiomeSearchCursor(radius), Mth.outFromOrigin(y, minY, maxY, 64).toArray());
        var cells = BiomeSearchCursor.cells(radius);
        int[] cellHeights = Mth.outFromOrigin(QuartPos.fromBlock(y), QuartPos.fromBlock(minY), QuartPos.fromBlock(maxY))
                .map(QuartPos::toBlock).toArray();
        detailed = new Samples(cells, cellHeights);
        minX = level.getWorldBorder().getMinX();
        maxX = level.getWorldBorder().getMaxX();
        minZ = level.getWorldBorder().getMinZ();
        maxZ = level.getWorldBorder().getMaxZ();
    }

    Iterator<? extends BlockPos> result() { return result; }

    boolean step(long deadline) {
        if (result != null) return true;
        if (closed) return false;
        if (pending != null) {
            if (!pending.isDone()) return false;
            var hit = pending.join();
            pending = null;
            checkLoaded = true;
            if (hit != null) {
                result = SpawnResolver.columns(hit, BiomeSearchCursor.CELL_MARGIN);
                return true;
            }
        }
        if (!collectLoaded(deadline)) return false;
        if ((checkLoaded || exhausted || !predictable) && !loaded.isEmpty()) {
            var pos = loaded.remove();
            var start = pos.getWorldPosition().atY(origin.getY());
            result = BlockPos.betweenClosed(start.offset(-2, 0, -2), start.offset(17, 0, 17)).iterator();
            checkLoaded = false;
            return true;
        }
        if (!predictable) throw new HeritageException("biome_source", "The dimension's biome source does not list the target and no safe match was found in loaded chunks within the search radius");
        if (exhausted) throw new HeritageException("not_found", "No matching location found within the configured search radius");
        pending = CompletableFuture.supplyAsync(this::sample);
        return false;
    }

    private boolean collectLoaded(long deadline) {
        if (visible == null) return true;
        while (visible.hasNext()) {
            if (System.nanoTime() >= deadline) return false;
            var holder = visible.next();
            var pos = holder.getPos();
            int x = Mth.clamp(origin.getX(), pos.getMinBlockX() - 2, pos.getMaxBlockX() + 2);
            int z = Mth.clamp(origin.getZ(), pos.getMinBlockZ() - 2, pos.getMaxBlockZ() + 2);
            if (!BiomeSearchCursor.withinRadius(x - (long) origin.getX(), z - (long) origin.getZ(), radius)) continue;
            var chunk = holder.getChunkIfPresent(ChunkStatus.BIOMES);
            if (chunk != null && Arrays.stream(chunk.getSections()).anyMatch(section -> section.getBiomes().maybeHas(targets::contains))) {
                loaded.add(pos);
            }
        }
        visible = null;
        return true;
    }

    private BlockPos sample() {
        long deadline = System.nanoTime() + 20000000;
        for (int work = 0; work < 4096 && !closed && System.nanoTime() < deadline; work++) {
            var samples = (turn++ & 7) == 0 ? detailed : broad;
            if (!samples.hasNext()) samples = samples == broad ? detailed : broad;
            if (!samples.hasNext()) {
                exhausted = true;
                return null;
            }
            var hit = samples.probe();
            if (hit != null) return hit;
        }
        return null;
    }

    private final class Samples {
        private final Iterator<BlockPos> columns;
        private final int[] heights;
        private BlockPos column;
        private int height;

        Samples(Iterator<BlockPos> columns, int[] heights) {
            this.columns = columns;
            this.heights = heights;
        }

        boolean hasNext() { return column != null || columns.hasNext(); }

        BlockPos probe() {
            if (column == null) {
                var offset = columns.next();
                column = origin.offset(offset.getX(), 0, offset.getZ());
                height = 0;
                int margin = BiomeSearchCursor.CELL_MARGIN;
                if (column.getX() < minX - margin || column.getX() >= maxX + margin
                        || column.getZ() < minZ - margin || column.getZ() >= maxZ + margin) {
                    column = null;
                    return null;
                }
            }
            var position = column;
            int y = heights[height++];
            if (height == heights.length) column = null;
            var biome = source.getNoiseBiome(QuartPos.fromBlock(position.getX()), QuartPos.fromBlock(y),
                    QuartPos.fromBlock(position.getZ()), sampler);
            if (!targets.contains(biome)) return null;
            column = null;
            return position.atY(y);
        }
    }

    void next() { result = null; }

    @Override
    public void close() {
        closed = true;
        if (pending != null) pending.cancel(false);
    }
}
