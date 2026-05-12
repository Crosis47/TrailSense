package crosis47.minecraft.trailsense.model;

import org.bukkit.Location;
import org.bukkit.World;

public record GridCell(String world, int cellX, int cellZ, int gridSizeChunks) {
    public static GridCell from(Location location, int gridSizeChunks) {
        World world = location.getWorld();
        if (world == null) {
            throw new IllegalArgumentException("Location must have a world");
        }

        int cellSize = gridSizeChunks * 16;
        int cellX = Math.floorDiv(location.getBlockX(), cellSize);
        int cellZ = Math.floorDiv(location.getBlockZ(), cellSize);
        return new GridCell(world.getName(), cellX, cellZ, gridSizeChunks);
    }

    public int cellSizeBlocks() {
        return gridSizeChunks * 16;
    }

    public int minBlockX() {
        return cellX * cellSizeBlocks();
    }

    public int maxBlockX() {
        return minBlockX() + cellSizeBlocks() - 1;
    }

    public int minBlockZ() {
        return cellZ * cellSizeBlocks();
    }

    public int maxBlockZ() {
        return minBlockZ() + cellSizeBlocks() - 1;
    }

    public int centerBlockX() {
        return minBlockX() + (cellSizeBlocks() / 2);
    }

    public int centerBlockZ() {
        return minBlockZ() + (cellSizeBlocks() / 2);
    }
}
