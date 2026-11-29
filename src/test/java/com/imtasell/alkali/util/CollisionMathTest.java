package com.imtasell.alkali.util;

import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Differential test: {@link CollisionMath#intersects} must return exactly what
 * vanilla's {@code entityBox.intersects(blockBox.offset(pos))} returns.
 *
 * <p>This is the predicate the {@code MixinBlock} injection uses to decide
 * whether a collision box has to be created at all, so any divergence here would
 * be a gameplay change (entities falling through blocks or being pushed by
 * blocks they do not touch).</p>
 */
public class CollisionMathTest {

    private static final BlockPos[] POSITIONS = {
            new BlockPos(0, 0, 0),
            new BlockPos(-1, -1, -1),
            new BlockPos(1, 64, -37),
            new BlockPos(-30000000, 255, 29999999),
            new BlockPos(16, 255, 16)
    };

    @Test
    public void matchesVanillaForRandomBoxes() {
        Random random = new Random(0x5EEDL);
        for (int i = 0; i < 200_000; i++) {
            AxisAlignedBB entityBox = randomBox(random);
            AxisAlignedBB blockBox = randomBox(random);
            BlockPos pos = POSITIONS[i % POSITIONS.length];

            boolean vanilla = entityBox.intersects(blockBox.offset(pos));
            boolean fast = CollisionMath.intersects(entityBox, blockBox, pos);

            assertEquals("mismatch for " + entityBox + " / " + blockBox + " @ " + pos, vanilla, fast);
        }
    }

    @Test
    public void touchingFacesDoNotIntersect() {
        AxisAlignedBB entity = new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
        // Block at x=1 has an offset box starting exactly at the entity's maxX.
        AxisAlignedBB block = new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
        BlockPos nextTo = new BlockPos(1, 0, 0);

        assertFalse(CollisionMath.intersects(entity, block, nextTo));
        assertEquals(entity.intersects(block.offset(nextTo)), CollisionMath.intersects(entity, block, nextTo));
    }

    @Test
    public void overlappingBoxIntersects() {
        AxisAlignedBB entity = new AxisAlignedBB(0.25D, 0.0D, 0.25D, 0.75D, 1.8D, 0.75D);
        AxisAlignedBB block = new AxisAlignedBB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);

        assertTrue(CollisionMath.intersects(entity, block, new BlockPos(0, 0, 0)));
        // Block below the feet only touches the entity box at y = 0.0, and vanilla's
        // intersects() uses strict comparisons.
        assertFalse(CollisionMath.intersects(entity, block, new BlockPos(0, -1, 0)));
        // Block above the feet overlaps because the entity is 1.8 blocks tall.
        assertTrue(CollisionMath.intersects(entity, block, new BlockPos(0, 1, 0)));
        assertFalse(CollisionMath.intersects(entity, block, new BlockPos(0, 2, 0)));
    }

    @Test
    public void handlesNonFiniteCoordinatesLikeVanilla() {
        double[] values = {0.0D, -0.0D, 1.0D, -1.0D, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        BlockPos pos = new BlockPos(3, 7, -9);

        for (double min : values) {
            for (double max : values) {
                AxisAlignedBB entity = new AxisAlignedBB(min, min, min, max, max, max);
                AxisAlignedBB block = new AxisAlignedBB(max, max, max, min, min, min);

                assertEquals(entity.intersects(block.offset(pos)),
                        CollisionMath.intersects(entity, block, pos));
            }
        }
    }

    private static AxisAlignedBB randomBox(Random random) {
        double a = (random.nextDouble() - 0.5D) * 4.0D;
        double b = (random.nextDouble() - 0.5D) * 4.0D;
        double c = (random.nextDouble() - 0.5D) * 4.0D;
        double d = a + random.nextDouble() * 2.0D;
        double e = b + random.nextDouble() * 2.0D;
        double f = c + random.nextDouble() * 2.0D;
        return new AxisAlignedBB(a, b, c, d, e, f);
    }
}
