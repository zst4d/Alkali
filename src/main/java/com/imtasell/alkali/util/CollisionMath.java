package com.imtasell.alkali.util;

import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;

/**
 * Arithmetically identical replacement for
 * {@code entityBox.intersects(blockBox.offset(pos))} that does not allocate the
 * offset box.
 *
 * <p>{@link AxisAlignedBB#offset(BlockPos)} creates
 * {@code new AxisAlignedBB(minX + x, minY + y, minZ + z, maxX + x, maxY + y, maxZ + z)}
 * and {@link AxisAlignedBB#intersects(AxisAlignedBB)} compares
 * {@code this.minX < other.maxX && this.maxX > other.minX && ...}. Folding the
 * offset into the comparison performs exactly the same additions and the same
 * comparisons, so the result - including NaN and infinite coordinates - is
 * bit-for-bit the same as vanilla.</p>
 */
public final class CollisionMath {

    private CollisionMath() {
    }

    /**
     * @return true when {@code blockBox} shifted by {@code pos} intersects {@code entityBox}
     */
    public static boolean intersects(AxisAlignedBB entityBox, AxisAlignedBB blockBox, BlockPos pos) {
        return intersects(entityBox, blockBox, pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * @return true when {@code blockBox} shifted by (x, y, z) intersects {@code entityBox}
     */
    public static boolean intersects(AxisAlignedBB entityBox, AxisAlignedBB blockBox, int x, int y, int z) {
        return entityBox.minX < blockBox.maxX + (double) x
                && entityBox.maxX > blockBox.minX + (double) x
                && entityBox.minY < blockBox.maxY + (double) y
                && entityBox.maxY > blockBox.minY + (double) y
                && entityBox.minZ < blockBox.maxZ + (double) z
                && entityBox.maxZ > blockBox.minZ + (double) z;
    }
}
