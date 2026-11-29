package com.imtasell.alkali.mixin;

import com.imtasell.alkali.config.Toggles;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collection;
import java.util.List;

/**
 * Removes a per-tick O(n) sweep that vanilla performs for nothing.
 *
 * <p>1.12.2 {@code World#updateEntities()} starts with</p>
 * <pre>this.loadedEntityList.removeAll(this.unloadedEntityList);</pre>
 * <p>{@code ArrayList#removeAll} walks (and rewrites) the entire backing array
 * comparing every loaded entity against the unload list - which is empty on the
 * overwhelming majority of ticks. The return value is discarded, so skipping
 * the call when the unload list is empty cannot change behaviour.</p>
 */
@Mixin(World.class)
public abstract class MixinWorld {

    @Redirect(
            method = "updateEntities",
            at = @At(value = "INVOKE", target = "Ljava/util/List;removeAll(Ljava/util/Collection;)Z"),
            require = 0,
            expect = 1
    )
    private boolean alkali$skipEmptyEntitySweep(List<Object> loadedEntities, Collection<?> unloadedEntities) {
        if (Toggles.worldEntityListCleanup && unloadedEntities.isEmpty()) {
            return false;
        }
        return loadedEntities.removeAll(unloadedEntities);
    }
}
