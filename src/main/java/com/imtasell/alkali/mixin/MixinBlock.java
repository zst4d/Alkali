package com.imtasell.alkali.mixin;

import com.imtasell.alkali.config.Toggles;
import com.imtasell.alkali.util.CollisionMath;
import net.minecraft.block.Block;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Stops {@code Block.addCollisionBoxToList} from allocating collision boxes that
 * are immediately thrown away.
 *
 * <p>Vanilla 1.12.2:</p>
 * <pre>
 * if (blockBox != NULL_AABB) {
 *     AxisAlignedBB box = blockBox.offset(pos);   // allocation
 *     if (entityBox.intersects(box)) collidingBoxes.add(box);
 * }
 * </pre>
 * <p>Every solid block inside the expanded query volume allocates an
 * {@link AxisAlignedBB} even when the entity is nowhere near it. Alkali evaluates
 * the identical comparison without the allocation.</p>
 *
 * <p><b>The helper body is only bypassed when it would do nothing.</b> The
 * injection cancels solely for a candidate whose offset box cannot intersect the
 * entity box - the case in which the vanilla body allocates a box, fails exactly
 * that test and discards it. A candidate that does intersect is left to the
 * original body, so a mod that reimplements, overwrites or injects into this
 * helper still executes its own code for every box that is actually added to the
 * list. Rewriting the vanilla expression here instead (adding the box ourselves
 * and cancelling unconditionally) would silently skip those other mods' code, so
 * it is deliberately not done.</p>
 *
 * <p>{@code NULL_AABB} is {@code null} in 1.12.2, so the guard is reproduced
 * exactly (and checked before the null-unsafe arithmetical test).</p>
 */
@Mixin(Block.class)
public abstract class MixinBlock {

    @Inject(
            method = "addCollisionBoxToList(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/math/AxisAlignedBB;Ljava/util/List;Lnet/minecraft/util/math/AxisAlignedBB;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            expect = 1
    )
    private static void alkali$skipDiscardedCollisionBox(BlockPos pos, AxisAlignedBB entityBox,
                                                         List<AxisAlignedBB> collidingBoxes,
                                                         @Nullable AxisAlignedBB blockBox, CallbackInfo ci) {
        if (!Toggles.blockCollisionBoxAllocation || blockBox == Block.NULL_AABB) {
            // Patch disabled, or the vanilla body would return immediately anyway.
            return;
        }

        if (!CollisionMath.intersects(entityBox, blockBox, pos)) {
            // The original body would allocate offset(pos), fail this exact test and
            // drop the box. Nothing else in the body has an observable effect, so it
            // is safe to stop here.
            ci.cancel();
        }
    }
}
