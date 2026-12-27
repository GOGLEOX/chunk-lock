package com.gogleox.chunklock.compat.journeymap;

import com.gogleox.chunklock.config.ChunkLockConfig;
import com.gogleox.chunklock.map.ClaimMapEntry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

/** Turns synced claims into map outlines. Shared by the JourneyMap 5 and JourneyMap 6 plugins. */
final class ClaimRegions {
    static final String OVERLAY_GROUP = "ChunkLock Claims";
    static final int OWNER_COLOR = 0x22aa44;
    static final int OTHER_COLOR = 0xcc3333;

    private ClaimRegions() {
    }

    static boolean isOverlayEnabled() {
        return ChunkLockConfig.ENABLE_JOURNEYMAP_OVERLAY.get();
    }

    static List<ClaimRegion> build(Collection<ClaimMapEntry> claims) {
        Map<RegionKey, Set<Cell>> cellsByOwner = new HashMap<>();

        for (ClaimMapEntry claim : claims) {
            if (!claim.ownedByCurrentPlayer() && !ChunkLockConfig.SHOW_OTHER_PLAYER_CLAIMS.get()) {
                continue;
            }

            RegionKey key = new RegionKey(claim.dimension(), claim.ownerId(), claim.ownerLastKnownName(), claim.ownedByCurrentPlayer());
            cellsByOwner.computeIfAbsent(key, ignored -> new HashSet<>()).add(new Cell(claim.chunkX(), claim.chunkZ()));
        }

        List<ClaimRegion> regions = new ArrayList<>();

        for (Map.Entry<RegionKey, Set<Cell>> entry : cellsByOwner.entrySet()) {
            Set<Cell> remaining = new HashSet<>(entry.getValue());

            while (!remaining.isEmpty()) {
                Cell start = remaining.iterator().next();
                List<List<BlockPos>> loops = buildLoops(collectConnectedCells(start, remaining));
                regions.add(new ClaimRegion(
                        entry.getKey().dimension(),
                        entry.getKey().ownerId(),
                        entry.getKey().ownerName(),
                        entry.getKey().ownedByCurrentPlayer(),
                        loops.get(0),
                        List.copyOf(loops.subList(1, loops.size()))
                ));
            }
        }

        regions.sort(Comparator
                .comparing((ClaimRegion region) -> region.dimension().toString())
                .thenComparing(ClaimRegion::ownerName)
                .thenComparingInt(region -> region.outline().get(0).getX())
                .thenComparingInt(region -> region.outline().get(0).getZ()));
        return regions;
    }

    private static Set<Cell> collectConnectedCells(Cell start, Set<Cell> remaining) {
        Set<Cell> component = new HashSet<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        queue.add(start);
        remaining.remove(start);

        while (!queue.isEmpty()) {
            Cell cell = queue.removeFirst();
            component.add(cell);

            for (Cell neighbor : cell.neighbors()) {
                if (remaining.remove(neighbor)) {
                    queue.add(neighbor);
                }
            }
        }

        return component;
    }

    /** Traces every edge loop of the connected cells: the outer outline first, then any gaps inside it. */
    static List<List<BlockPos>> buildLoops(Set<Cell> cells) {
        Map<Corner, List<Corner>> edges = new HashMap<>();

        for (Cell cell : cells) {
            int x = cell.x();
            int z = cell.z();

            if (!cells.contains(new Cell(x, z - 1))) {
                addEdge(edges, new Corner(x, z), new Corner(x + 1, z));
            }
            if (!cells.contains(new Cell(x + 1, z))) {
                addEdge(edges, new Corner(x + 1, z), new Corner(x + 1, z + 1));
            }
            if (!cells.contains(new Cell(x, z + 1))) {
                addEdge(edges, new Corner(x + 1, z + 1), new Corner(x, z + 1));
            }
            if (!cells.contains(new Cell(x - 1, z))) {
                addEdge(edges, new Corner(x, z + 1), new Corner(x, z));
            }
        }

        List<List<BlockPos>> loops = new ArrayList<>();

        while (!edges.isEmpty()) {
            // The top-left corner left over always belongs to the outer outline first
            Corner start = edges.keySet().stream()
                    .min(Comparator.comparingInt(Corner::z).thenComparingInt(Corner::x))
                    .orElseThrow();
            List<BlockPos> points = new ArrayList<>();
            Corner previous = null;
            Corner current = start;

            do {
                points.add(current.toBlockPos());
                Corner next = takeNextCorner(edges, previous, current);
                previous = current;
                current = next;
            } while (!current.equals(start));

            loops.add(simplifyCollinear(points));
        }

        return loops;
    }

    private static void addEdge(Map<Corner, List<Corner>> edges, Corner from, Corner to) {
        edges.computeIfAbsent(from, ignored -> new ArrayList<>()).add(to);
    }

    private static Corner takeNextCorner(Map<Corner, List<Corner>> edges, Corner previous, Corner current) {
        List<Corner> corners = edges.get(current);
        Corner next = corners.get(0);

        // Two chunks that only touch at this corner: turn left, so a gap inside stays separate from the outline
        if (corners.size() > 1 && previous != null) {
            int leftX = current.x() + (current.z() - previous.z());
            int leftZ = current.z() - (current.x() - previous.x());
            Corner left = new Corner(leftX, leftZ);
            next = corners.contains(left) ? left : next;
        }

        corners.remove(next);
        if (corners.isEmpty()) {
            edges.remove(current);
        }

        return next;
    }

    private static List<BlockPos> simplifyCollinear(List<BlockPos> points) {
        List<BlockPos> simplified = new ArrayList<>();

        for (int index = 0; index < points.size(); index++) {
            BlockPos previous = points.get((index - 1 + points.size()) % points.size());
            BlockPos current = points.get(index);
            BlockPos next = points.get((index + 1) % points.size());

            boolean sameX = previous.getX() == current.getX() && current.getX() == next.getX();
            boolean sameZ = previous.getZ() == current.getZ() && current.getZ() == next.getZ();

            if (!sameX && !sameZ) {
                simplified.add(current);
            }
        }

        return simplified.size() >= 4 ? simplified : points;
    }

    private record RegionKey(ResourceLocation dimension, UUID ownerId, String ownerName, boolean ownedByCurrentPlayer) {
        private RegionKey {
            Objects.requireNonNull(dimension, "dimension");
            Objects.requireNonNull(ownerId, "ownerId");
            Objects.requireNonNull(ownerName, "ownerName");
        }
    }

    record ClaimRegion(ResourceLocation dimension, UUID ownerId, String ownerName, boolean ownedByCurrentPlayer, List<BlockPos> outline, List<List<BlockPos>> holes) {
    }

    record Cell(int x, int z) {
        private List<Cell> neighbors() {
            return List.of(
                    new Cell(x + 1, z),
                    new Cell(x - 1, z),
                    new Cell(x, z + 1),
                    new Cell(x, z - 1)
            );
        }
    }

    private record Corner(int x, int z) {
        private BlockPos toBlockPos() {
            return new BlockPos(x << 4, 64, z << 4);
        }
    }
}
