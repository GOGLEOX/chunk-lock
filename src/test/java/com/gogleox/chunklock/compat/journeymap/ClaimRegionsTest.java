package com.gogleox.chunklock.compat.journeymap;

import com.gogleox.chunklock.compat.journeymap.ClaimRegions.Cell;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class ClaimRegionsTest {
    private ClaimRegionsTest() {
    }

    public static void main(String[] args) {
        check("single chunk", 1, "#");
        check("L shape", 1, "#.", "##");
        check("ring with a gap", 2, "###", "#.#", "###");
        check("gap touching the outside corner", 2, "###", "#.#", "##.");
        check("two gaps touching at a corner", 3, "####", "#.##", "##.#", "####");
        checkRandomShapes();
        System.out.println("Claim outline validation passed.");
    }

    private static void check(String name, int expectedLoops, String... rows) {
        Set<Cell> cells = new HashSet<>();
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows[z].length(); x++) {
                if (rows[z].charAt(x) == '#') {
                    cells.add(new Cell(x, z));
                }
            }
        }

        List<List<BlockPos>> loops = ClaimRegions.buildLoops(cells);
        require(loops.size() == expectedLoops, name + ": expected " + expectedLoops + " loops, got " + loops.size());
        checkArea(name, cells, loops);
    }

    private static void checkRandomShapes() {
        Random random = new Random(42);
        for (int round = 0; round < 2_000; round++) {
            Set<Cell> cells = new HashSet<>();
            int x = 0;
            int z = 0;
            for (int step = 0; step < 60; step++) {
                cells.add(new Cell(x, z));
                if (random.nextBoolean()) {
                    x += random.nextBoolean() ? 1 : -1;
                } else {
                    z += random.nextBoolean() ? 1 : -1;
                }
            }
            checkArea("random shape " + round, cells, ClaimRegions.buildLoops(cells));
        }
    }

    /** The outline is positive and gaps are negative, so together they must add up to the claimed area. */
    private static void checkArea(String name, Set<Cell> cells, List<List<BlockPos>> loops) {
        long total = 0;
        for (int index = 0; index < loops.size(); index++) {
            long area = area(loops.get(index));
            require(index == 0 ? area > 0 : area < 0, name + ": loop " + index + " has the wrong direction");
            total += area;
        }
        require(total == cells.size() * 256L, name + ": outline covers " + total + " blocks, expected " + cells.size() * 256L);
    }

    private static long area(List<BlockPos> points) {
        long twice = 0;
        for (int index = 0; index < points.size(); index++) {
            BlockPos from = points.get(index);
            BlockPos to = points.get((index + 1) % points.size());
            twice += (long) from.getX() * to.getZ() - (long) to.getX() * from.getZ();
        }
        return twice / 2;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
