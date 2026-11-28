package com.jvn.kingdomsheritage.server;

import com.jvn.kingdomsheritage.HeritageConfig;
import com.jvn.kingdomsheritage.data.HeritageCatalog;
import com.jvn.kingdomsheritage.data.HeritageException;
import com.jvn.kingdomsheritage.data.SpawnDefinition;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

public final class SpawnResolver {
    public record Destination(ServerLevel level, BlockPos position) {}
    private record CacheKey(ServerLevel level, SpawnDefinition.Kind kind, ResourceLocation target, boolean tag,
                            ResourceLocation piece, BlockPos origin, int radius) {}
    private record Located(BlockPos position, StructureStart structure) {}
    private static final int PARTY_RADIUS = 6;
    private static final LinkedHashMap<CacheKey, Located> CACHE = new LinkedHashMap<>();
    private static long cachedRevision = -1;

    private SpawnResolver() {}

    public static void clearCache() {
        CACHE.clear();
        cachedRevision = -1;
    }

    public static final class Search implements AutoCloseable {
        private final ServerLevel level;
        private final SpawnDefinition definition;
        private final BlockPos original;
        private final BlockPos origin;
        private final CacheKey cacheKey;
        private final SpawnChunks chunks;
        private final HolderSet<Biome> biomes;
        private long deadline;
        private Iterator<? extends BlockPos> columns;
        private BlockPos pendingColumn;
        private Located cached;
        private StructureStart structure;
        private BiomeSpawnSearch biomeSearch;
        private StructureSpawnResolver.Search structureSearch;
        private boolean initialized;
        private boolean located;
        private int attempts;
        private Destination destination;
        private long workNanos;

        public Search(ServerPlayer player, SpawnDefinition definition, BlockPos original) {
            this.definition = definition.choose(player.getRandom());
            this.original = original;
            level = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, this.definition.dimension()));
            if (level == null) throw new HeritageException("dimension", "Dimension is unavailable: %s", this.definition.dimension().toString());
            biomes = this.definition.kind() == SpawnDefinition.Kind.BIOME ? validateBiome(level, this.definition) : null;
            chunks = new SpawnChunks(level);
            origin = level.getSharedSpawnPos();
            cacheKey = new CacheKey(level, this.definition.kind(), this.definition.target(), this.definition.targetTag(),
                    this.definition.piece(), origin, searchRadius(this.definition));
        }

        public SpawnDefinition definition() { return definition; }
        public Destination destination() { return destination; }
        public long workMillis() { return workNanos / 1000000; }
        public String stage() { return located ? "checking" : "searching"; }

        boolean preparePartyArrival() {
            return chunks.prepare(destination.position(), PARTY_RADIUS + (biomes == null ? 1 : 2));
        }

        private boolean withinSearchRadius(BlockPos position) {
            return switch (definition.kind()) {
                case BIOME, STRUCTURE, RANDOM -> withinRadius((long) position.getX() - origin.getX(),
                        (long) position.getZ() - origin.getZ(), cacheKey.radius());
                default -> true;
            };
        }

        boolean validLanding(BlockPos position) {
            return withinSearchRadius(position) && safe(level, position) && (biomes == null || biomes.contains(level.getBiome(position)));
        }

        Destination partyArrival(List<BlockPos> assigned) {
            if (assigned.isEmpty()) return destination;
            Predicate<BlockPos> safeArrival = candidate ->
                    level.hasChunksAt(candidate.offset(-1, 0, -1), candidate.offset(1, 0, 1)) && validLanding(candidate);
            Predicate<BlockPos> inside = structure == null ? null : candidate -> StructureSpawnResolver.contains(structure, candidate);
            return new Destination(level, partyPosition(destination.position(), assigned, safeArrival, inside));
        }

        public boolean step() {
            if (destination != null) return true;
            long start = System.nanoTime();
            try {
                checkTimeout(start);
                if (!located) {
                    long slice = definition.kind() == SpawnDefinition.Kind.STRUCTURE ? 1_000_000 : 4_000_000;
                    if (!locate(start + slice)) return false;
                    located = true;
                    if (destination != null) return true;
                }
                for (int count = 0; count < 8 && System.nanoTime() - start < 4000000; count++) {
                    if (pendingColumn == null) {
                        if (definition.kind() == SpawnDefinition.Kind.RANDOM) {
                            if (attempts >= 96) throw new HeritageException("random", "No safe random location found. Please try again or choose another location");
                            pendingColumn = randomColumn(origin, cacheKey.radius(), level.getWorldBorder(), level.random);
                        } else {
                            if (!columns.hasNext()) {
                                if (biomeSearch == null) throw new HeritageException("ground", "No safe ground found at this location. Choose another location or ask an administrator to check its terrain");
                                biomeSearch.next();
                                located = false;
                                return false;
                            }
                            pendingColumn = columns.next();
                        }
                    }
                    if (!withinSearchRadius(pendingColumn) || !level.getWorldBorder().isWithinBounds(pendingColumn.getX() + 0.5, pendingColumn.getZ() + 0.5)) {
                        pendingColumn = null;
                        continue;
                    }
                    if (!chunks.prepare(pendingColumn, biomes == null ? 1 : 2)) return false;
                    if (definition.kind() == SpawnDefinition.Kind.RANDOM) attempts++;
                    var position = ground(level, pendingColumn, biomes);
                    pendingColumn = null;
                    if (position.isPresent()) {
                        complete(position.get());
                        return true;
                    }
                }
                return false;
            } finally {
                workNanos += System.nanoTime() - start;
            }
        }

        private void checkTimeout(long now) {
            if (biomes == null && definition.kind() != SpawnDefinition.Kind.STRUCTURE) return;
            if (deadline == 0) {
                int seconds = biomes == null ? HeritageConfig.STRUCTURE_SEARCH_TIMEOUT.get() : HeritageConfig.BIOME_SEARCH_TIMEOUT.get();
                if (seconds == 0) return;
                deadline = now + TimeUnit.SECONDS.toNanos(seconds);
            }
            if (now - deadline < 0) return;
            close();
            if (biomes != null) throw new HeritageException("biome_search_timeout", "The biome search timed out before a safe destination was ready");
            throw new HeritageException("structure_search_timeout", "The structure search timed out before a safe destination was ready. Try again or choose another location");
        }

        private boolean locate(long deadline) {
            if (!initialized) {
                if (cachedRevision != HeritageCatalog.revision()) {
                    clearCache();
                    cachedRevision = HeritageCatalog.revision();
                }
                if (definition.kind() == SpawnDefinition.Kind.BIOME || definition.kind() == SpawnDefinition.Kind.STRUCTURE) cached = CACHE.get(cacheKey);
                initialized = true;
            }
            if (cached != null) {
                var position = cached.position();
                if (!chunks.prepare(position, biomes == null ? 1 : 2)) return false;
                if (validLanding(position)) {
                    var previous = cached.structure();
                    if (previous != null) {
                        var chunk = chunks.structure(previous.getChunkPos());
                        if (chunk == null) return false;
                        structure = chunk.getStartForStructure(previous.getStructure());
                    }
                    if (previous == null || structure != null && StructureSpawnResolver.contains(structure, position)) {
                        destination = new Destination(level, position);
                        return true;
                    }
                }
                CACHE.remove(cacheKey);
                cached = null;
            }
            if (definition.kind() == SpawnDefinition.Kind.DEFAULT) {
                BlockPos preferred = level == level.getServer().overworld() ? original : origin;
                if (!chunks.prepare(preferred)) return false;
                if (safe(level, preferred)) complete(preferred);
                else columns = columns(preferred, 32);
            } else if (definition.kind() == SpawnDefinition.Kind.FIXED) {
                BlockPos position = new BlockPos(definition.x(), definition.y(), definition.z());
                if (!chunks.prepare(position)) return false;
                if (!safe(level, position)) throw new HeritageException("fixed", "The configured location is obstructed or unsafe");
                complete(position);
            } else if (definition.kind() == SpawnDefinition.Kind.STRUCTURE) {
                if (structureSearch == null) structureSearch = new StructureSpawnResolver.Search(level, definition, origin, chunks);
                if (!structureSearch.step(deadline)) return false;
                structure = structureSearch.structure();
                complete(structureSearch.result());
            } else if (definition.kind() == SpawnDefinition.Kind.BIOME) {
                if (biomeSearch == null) biomeSearch = new BiomeSpawnSearch(level, biomes, origin, cacheKey.radius());
                if (!biomeSearch.step(deadline)) return false;
                columns = biomeSearch.result();
            }
            return true;
        }

        @Override
        public void close() {
            if (biomeSearch != null) biomeSearch.close();
            if (structureSearch != null) structureSearch.close();
            chunks.close();
        }

        private void complete(BlockPos position) {
            destination = new Destination(level, position);
            if (definition.kind() == SpawnDefinition.Kind.BIOME || definition.kind() == SpawnDefinition.Kind.STRUCTURE) {
                if (CACHE.size() >= 128) CACHE.remove(CACHE.keySet().iterator().next());
                CACHE.put(cacheKey, new Located(position, structure));
            }
        }
    }

    static boolean withinRadius(long dx, long dz, int radius) {
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    static BlockPos randomColumn(BlockPos origin, int radius, WorldBorder border, RandomSource random) {
        int minX = Math.max(origin.getX() - radius, Mth.ceil(border.getMinX() - 0.2));
        int maxX = Math.min(origin.getX() + radius, Mth.floor(border.getMaxX() - 0.8));
        int minZ = Math.max(origin.getZ() - radius, Mth.ceil(border.getMinZ() - 0.2));
        int maxZ = Math.min(origin.getZ() + radius, Mth.floor(border.getMaxZ() - 0.8));
        if (minX > maxX || minZ > maxZ || !withinRadius(Mth.clamp(origin.getX(), minX, maxX) - (long) origin.getX(),
                Mth.clamp(origin.getZ(), minZ, maxZ) - (long) origin.getZ(), radius)) {
            throw new HeritageException("random", "No safe random location found. Please try again or choose another location");
        }
        return new BlockPos(random.nextIntBetweenInclusive(minX, maxX), origin.getY(), random.nextIntBetweenInclusive(minZ, maxZ));
    }

    static int searchRadius(SpawnDefinition definition) {
        if (definition.kind() == SpawnDefinition.Kind.RANDOM) {
            return definition.randomRadius() == 0 ? HeritageConfig.RANDOM_RADIUS.get() : definition.randomRadius();
        }
        if (definition.searchRadius() != 0) return definition.searchRadius();
        return switch (definition.kind()) {
            case STRUCTURE -> Math.max(HeritageConfig.SEARCH_RADIUS.get(), HeritageConfig.STRUCTURE_SEARCH_RADIUS.get());
            case BIOME -> Math.max(HeritageConfig.SEARCH_RADIUS.get(), HeritageConfig.BIOME_SEARCH_RADIUS.get());
            default -> HeritageConfig.SEARCH_RADIUS.get();
        };
    }

    static HolderSet<Biome> validateBiome(ServerLevel level, SpawnDefinition definition) {
        var registry = level.registryAccess().registryOrThrow(Registries.BIOME);
        if (definition.targetTag()) {
            var tag = registry.getTag(TagKey.create(Registries.BIOME, definition.target()));
            if (tag.isPresent() && tag.get().size() > 0) return tag.get();
        } else {
            var holder = registry.getHolder(ResourceKey.create(Registries.BIOME, definition.target()));
            if (holder.isPresent()) return HolderSet.direct(holder.get());
        }
        throw new HeritageException("biome", "Unknown biome: %s", definition.target().toString());
    }

    static Iterator<BlockPos> columns(BlockPos center, int radius) {
        return new Iterator<>() {
            private int current;
            private Iterator<BlockPos> positions = ring(center, 0);

            @Override public boolean hasNext() { return positions.hasNext() || current < radius; }

            @Override
            public BlockPos next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                if (!positions.hasNext()) positions = ring(center, ++current);
                return positions.next();
            }
        };
    }

    static Iterator<BlockPos> ring(BlockPos center, int radius) {
        return new Iterator<>() {
            private int x = -radius;
            private int z = -radius;

            @Override public boolean hasNext() { return x <= radius; }

            @Override
            public BlockPos next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                BlockPos position = center.offset(x, 0, z);
                if (x == -radius || x == radius) {
                    if (++z > radius) { x++; z = -radius; }
                } else if (z == -radius) {
                    z = radius;
                } else {
                    x++;
                    z = -radius;
                }
                return position;
            }
        };
    }

    static Optional<BlockPos> nearby(ServerLevel level, BlockPos center, int radius, HolderSet<Biome> biomes) {
        var columns = columns(center, radius);
        while (columns.hasNext()) {
            BlockPos column = columns.next();
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            var position = ground(level, column, biomes);
            if (position.isPresent()) return position;
        }
        return Optional.empty();
    }

    static Optional<BlockPos> ground(ServerLevel level, BlockPos column, HolderSet<Biome> biomes) {
        int x = column.getX();
        int z = column.getZ();
        var chunk = level.getChunk(x >> 4, z >> 4);
        boolean ceiling = level.dimensionType().hasCeiling();
        if (!ceiling) {
            var surface = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1, z);
            if (safe(level, surface) && (biomes == null || biomes.contains(level.getBiome(surface)))) return Optional.of(surface);
            if (biomes == null) return Optional.empty();
        }
        int bottom = level.getMinBuildHeight() + 1;
        int top = Math.min(level.getMaxBuildHeight() - 2, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1);
        if (ceiling) top = Math.min(top, level.getMinBuildHeight() + level.dimensionType().logicalHeight() - 2);
        if (top < bottom) return Optional.empty();
        var heights = Mth.outFromOrigin(Mth.clamp(biomes == null ? top : column.getY(), bottom, top),
                bottom, top).iterator();
        while (heights.hasNext()) {
            var position = new BlockPos(x, heights.nextInt(), z);
            if (chunk.getBlockState(position.below()).isAir() || chunk.getBlockState(position).isCollisionShapeFullBlock(level, position)) continue;
            if ((biomes == null || biomes.contains(level.getBiome(position))) && safe(level, position)) return Optional.of(position);
        }
        return Optional.empty();
    }

    static BlockPos partyPosition(BlockPos anchor, List<BlockPos> assigned, Predicate<BlockPos> safe, Predicate<BlockPos> preferred) {
        if (preferred != null) {
            var position = findPartyPosition(anchor, assigned, preferred.and(safe));
            if (position != null) return position;
        }
        var position = findPartyPosition(anchor, assigned, safe);
        return position == null ? anchor : position;
    }

    private static BlockPos findPartyPosition(BlockPos anchor, List<BlockPos> assigned, Predicate<BlockPos> safe) {
        for (int spacing : new int[]{3, 1}) {
            for (int radius = spacing; radius <= PARTY_RADIUS; radius++) {
                var candidates = ring(anchor, radius);
                while (candidates.hasNext()) {
                    var column = candidates.next();
                    if (assigned.stream().anyMatch(other -> {
                        int dx = other.getX() - column.getX(), dz = other.getZ() - column.getZ();
                        return dx * dx + dz * dz < spacing * spacing;
                    })) continue;
                    for (int dy : new int[]{0, 1, -1, 2, -2}) {
                        var candidate = column.offset(0, dy, 0);
                        if (safe.test(candidate)) return candidate;
                    }
                }
            }
        }
        return null;
    }

    static boolean safe(ServerLevel level, BlockPos position) {
        AABB body = new AABB(position.getX() + 0.2, position.getY(), position.getZ() + 0.2,
                position.getX() + 0.8, position.getY() + 1.8, position.getZ() + 0.8);
        if (position.getY() <= level.getMinBuildHeight() || position.getY() + 2 > level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(body)) return false;
        level.getChunkAt(position);
        if (!level.noCollision(body) || level.containsAnyLiquid(body)) return false;
        var ground = level.getBlockState(position.below());
        if (!ground.isFaceSturdy(level, position.below(), net.minecraft.core.Direction.UP)
                || ground.is(BlockTags.LEAVES)) return false;
        for (BlockPos nearby : BlockPos.betweenClosed(position.offset(-1, -1, -1), position.offset(1, 1, 1))) {
            var block = level.getBlockState(nearby);
            if (block.is(Blocks.LAVA) || block.is(Blocks.FIRE) || block.is(Blocks.SOUL_FIRE)
                    || block.is(Blocks.MAGMA_BLOCK) || block.is(Blocks.CACTUS) || block.is(Blocks.CAMPFIRE)
                    || block.is(Blocks.SOUL_CAMPFIRE) || block.is(Blocks.POWDER_SNOW)
                    || block.is(Blocks.SWEET_BERRY_BUSH) || block.is(Blocks.WITHER_ROSE)
                    || block.is(Blocks.NETHER_PORTAL) || block.is(Blocks.END_PORTAL) || block.is(Blocks.END_GATEWAY)) return false;
        }
        return true;
    }
}
