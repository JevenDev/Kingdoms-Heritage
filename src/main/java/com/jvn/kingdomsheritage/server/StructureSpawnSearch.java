package com.jvn.kingdomsheritage.server;

import com.jvn.kingdomsheritage.HeritageConfig;
import com.jvn.kingdomsheritage.compat.LimitedStructuresCompat;
import com.jvn.kingdomsheritage.data.HeritageException;
import com.jvn.kingdomsheritage.data.SpawnDefinition;
import com.jvn.kingdomsheritage.mixin.LevelStructureCheck;
import com.jvn.kingdomsheritage.mixin.StoredStructureStarts;
import com.jvn.kingdomsheritage.server.StructureSearchCursor.Candidate;
import com.jvn.kingdomsheritage.server.StructureSearchCursor.Group;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.ChunkScanAccess;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.storage.LevelResource;

final class StructureSpawnSearch implements AutoCloseable {
    private record Placements(List<Candidate> candidates, boolean exhausted) {}
    private record Probe(Candidate candidate, boolean loaded, boolean present) {}
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(2, task -> {
        var thread = new Thread(task, "heritage-structure-search");
        thread.setDaemon(true);
        return thread;
    });
    private final ServerLevel level;
    private final SpawnChunks chunks;
    private final Set<Structure> existingOnly;
    private final int placementBatchSize;
    private final StoredStructureStarts liveStarts;
    private final Supplier<StructureCheck> presenceChecks;
    private final ChunkGeneratorStructureState state;
    private final CompletableFuture<StructureSearchCursor> candidates;
    private StructureSearchCursor cursor;
    private Iterator<Probe> candidateBatch = java.util.Collections.emptyIterator();
    private Iterator<Candidate> placements = java.util.Collections.emptyIterator();
    private CompletableFuture<Placements> locating;
    private CompletableFuture<Candidate> probing;
    private Candidate pending;
    private Iterator<StructureStart> starts = java.util.Collections.emptyIterator();
    private final int candidateLimit = HeritageConfig.STRUCTURE_SEARCH_CANDIDATES.get();
    private long candidatesQueued;
    private boolean limited;
    private boolean exhausted;
    private boolean rejected;
    private volatile boolean closed;
    private StructureStart result;

    StructureSpawnSearch(ServerLevel level, SpawnDefinition definition, BlockPos origin, SpawnChunks chunks) {
        this.level = level;
        this.chunks = chunks;
        if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) {
            throw new HeritageException("structures_disabled", "Structure generation is disabled in this world");
        }
        int radius = StructureSearchCursor.searchableRadius(origin, level.getWorldBorder(), SpawnResolver.searchRadius(definition));
        int initialRadius = Math.min(radius, HeritageConfig.SEARCH_RADIUS.get());
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        var directory = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT));
        var scanner = source.chunkScanner();
        var storage = scanner instanceof IOWorker ? existingRegions(directory.resolve("region"), scanner) : scanner;
        presenceChecks = () -> new StructureCheck(storage, level.registryAccess(), level.getStructureManager(),
                level.dimension(), generator, source.randomState(), LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight()),
                generator.getBiomeSource(), level.getSeed(), level.getServer().getFixerUpper());
        state = source.getGeneratorState();
        var placements = new LinkedHashMap<StructurePlacement, List<Holder<Structure>>>();
        var targets = StructureSpawnResolver.targets(level, definition);
        existingOnly = scanner instanceof IOWorker ? LimitedStructuresCompat.existingOnly(level, targets) : Set.of();
        placementBatchSize = candidateLimit == 0 && existingOnly.size() == targets.size() ? 512 : 128;
        liveStarts = (StoredStructureStarts) ((LevelStructureCheck) level).kingdomsheritage$structureCheck();
        for (var holder : targets) {
            for (var placement : state.getPlacementsForStructure(holder)) {
                placements.computeIfAbsent(placement, key -> new ArrayList<>()).add(holder);
            }
        }
        var grids = new ArrayList<Group>();
        var concentricGroups = new ArrayList<Group>();
        for (var entry : placements.entrySet()) {
            var value = new Group(entry.getKey(), List.copyOf(entry.getValue()));
            if (entry.getKey() instanceof ConcentricRingsStructurePlacement) concentricGroups.add(value);
            else grids.add(value);
        }
        if (grids.isEmpty() && concentricGroups.isEmpty()) {
            throw new HeritageException("structure_placement", "No supported structure placements are available for this target in this dimension");
        }
        candidates = CompletableFuture.supplyAsync(() -> {
            var rings = new ArrayList<Candidate>();
            for (var value : concentricGroups) {
                if (closed) break;
                var positions = state.getRingPositionsFor((ConcentricRingsStructurePlacement) value.placement());
                if (positions != null) for (var pos : positions) rings.add(new Candidate(value, pos));
            }
            rings.sort(java.util.Comparator.comparingDouble(candidate -> {
                var location = candidate.group().placement().getLocatePos(candidate.chunk());
                double x = (double) location.getX() - origin.getX();
                double z = (double) location.getZ() - origin.getZ();
                return x * x + z * z;
            }));
            return new StructureSearchCursor(state.getLevelSeed(), origin, initialRadius, radius, grids, rings);
        }, WORKERS);
    }

    private static ChunkScanAccess existingRegions(Path directory, ChunkScanAccess storage) {
        return (pos, visitor) -> {
            // opening a missing anvil region for a speculative read can create an empty file
            var region = directory.resolve("r." + pos.getRegionX() + "." + pos.getRegionZ() + ".mca");
            if (Files.notExists(region)) return CompletableFuture.completedFuture(null);
            return storage.scanChunk(pos, visitor);
        };
    }

    StructureStart result() { return result; }

    void next() {
        result = null;
        rejected = true;
    }

    boolean step(long deadline) {
        if (closed) return false;
        if (result != null) return true;
        if (cursor == null) {
            if (!candidates.isDone()) return false;
            cursor = candidates.join();
        }
        for (int work = 0; work < 128 && System.nanoTime() < deadline; work++) {
            if (starts.hasNext()) {
                result = starts.next();
                return true;
            }
            if (pending == null) {
                if (probing == null) {
                    if (!candidateBatch.hasNext() && !prepareBatch(deadline)) return false;
                    var batch = candidateBatch;
                    probing = CompletableFuture.supplyAsync(() -> probe(batch), WORKERS);
                    return false;
                }
                if (!probing.isDone()) return false;
                pending = probing.join();
                probing = null;
                if (pending == null) continue;
            }
            var candidate = pending;
            var location = candidate.group().placement().getLocatePos(candidate.chunk());
            if (!level.getWorldBorder().isWithinBounds(location)) {
                pending = null;
                continue;
            }
            var chunk = chunks.structure(candidate.chunk());
            if (chunk == null) return false;
            pending = null;
            starts = candidate.group().structures().stream().map(holder -> chunk.getStartForStructure(holder.value()))
                    .filter(start -> start != null && start.isValid()).toList().iterator();
        }
        return false;
    }

    @Override
    public void close() {
        closed = true;
        candidates.cancel(false);
        if (locating != null) locating.cancel(false);
        if (probing != null) probing.cancel(false);
    }

    private boolean prepareBatch(long deadline) {
        if (limited) throw new HeritageException("structure_search_limit", "Checked %s candidate placements without finding a safe structure destination. Choose another location", candidateLimit);
        if (!placements.hasNext()) {
            if (exhausted) {
                if (rejected) throw new HeritageException("structure_room", "No safe standing room found inside this structure within the search limit");
                throw new HeritageException("not_found", "No matching location found within the configured search radius");
            }
            if (locating == null) locating = CompletableFuture.supplyAsync(this::placements, WORKERS);
            if (!locating.isDone()) return false;
            var batch = locating.join();
            placements = batch.candidates().iterator();
            exhausted = batch.exhausted();
            // overlap one placement batch with presence checks, without requesting more chunks
            locating = exhausted ? null : CompletableFuture.supplyAsync(this::placements, WORKERS);
        }
        candidateBatch = probes(deadline).iterator();
        return candidateBatch.hasNext();
    }

    private Placements placements() {
        var batch = new ArrayList<Candidate>();
        long deadline = System.nanoTime() + 20000000;
        while (!closed && batch.size() < placementBatchSize && System.nanoTime() < deadline) {
            var candidate = cursor.next();
            if (candidate == null) return new Placements(batch, true);
            if (!cursor.includes(candidate)) continue;
            var placement = candidate.group().placement();
            var pos = candidate.chunk();
            if (placement.isStructureChunk(state, pos.x, pos.z)) batch.add(candidate);
        }
        return new Placements(batch, false);
    }

    private List<Probe> probes(long deadline) {
        var batch = new ArrayList<Probe>();
        while (placements.hasNext() && System.nanoTime() < deadline) {
            var candidate = placements.next();
            var pos = candidate.chunk();
            if (level.getWorldBorder().isWithinBounds(candidate.group().placement().getLocatePos(pos))) {
                if (candidateLimit > 0 && candidatesQueued >= candidateLimit) {
                    limited = true;
                    break;
                }
                candidatesQueued++;
                var holder = level.getChunkSource().chunkMap.getVisibleChunkIfPresent(pos.toLong());
                var loaded = holder == null ? null : holder.getChunkIfPresent(ChunkStatus.STRUCTURE_STARTS);
                if (loaded == null) {
                    // starts can leave the visible chunk map before their region has been written
                    var known = liveStarts.kingdomsheritage$knownStarts().get(pos.toLong());
                    if (known != null) {
                        boolean present = candidate.group().structures().stream().anyMatch(target -> known.containsKey(target.value()));
                        batch.add(new Probe(candidate, true, present));
                        continue;
                    }
                }
                boolean present = loaded != null && candidate.group().structures().stream().anyMatch(target -> {
                    var start = loaded.getStartForStructure(target.value());
                    return start != null && start.isValid();
                });
                batch.add(new Probe(candidate, loaded != null, present));
            }
        }
        return batch;
    }

    private Candidate probe(Iterator<Probe> batch) {
        // discard vanilla's per-chunk caches between slices to bound sparse-search memory
        var presenceCheck = presenceChecks.get();
        long deadline = System.nanoTime() + 20000000;
        while (!closed && batch.hasNext() && System.nanoTime() < deadline) {
            var probe = batch.next();
            var candidate = probe.candidate;
            if (probe.loaded) {
                if (probe.present) return candidate;
                continue;
            }
            for (var target : candidate.group().structures()) {
                if (closed) return null;
                var pos = candidate.chunk();
                // capped targets can still have saved starts, including ones outside the initial radius
                var result = existingOnly.contains(target.value())
                        ? ((StoredStructureStarts) presenceCheck).kingdomsheritage$readStarts(pos, target.value(), false, pos.toLong())
                        : presenceCheck.checkStart(pos, target.value(), candidate.group().placement(), false);
                if (result != null && result != StructureCheckResult.START_NOT_PRESENT) return candidate;
            }
        }
        return null;
    }
}
