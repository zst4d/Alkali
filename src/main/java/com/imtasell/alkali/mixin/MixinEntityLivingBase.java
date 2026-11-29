package com.imtasell.alkali.mixin;

import com.imtasell.alkali.config.Toggles;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * Avoids an iterator allocation for entities without potion effects.
 *
 * <p>1.12.2 {@code EntityLivingBase#updatePotionEffects()} begins with</p>
 * <pre>Iterator&lt;Potion&gt; it = this.activePotionsMap.keySet().iterator();</pre>
 * <p>{@code HashMap#keySet()} itself is allocation-free but {@code iterator()}
 * creates a new {@code KeyIterator} on every entity tick, for every living
 * entity, even when the map is empty (which is the normal state for mobs).
 * Returning the shared empty set's iterator when the map is empty removes the
 * allocation and leaves the loop with nothing to do, exactly like vanilla.</p>
 */
@Mixin(EntityLivingBase.class)
public abstract class MixinEntityLivingBase {

    @Redirect(
            method = "updatePotionEffects",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;keySet()Ljava/util/Set;"),
            require = 0,
            expect = 1
    )
    private Set<Potion> alkali$skipEmptyPotionIteration(Map<Potion, PotionEffect> activePotions) {
        if (Toggles.entityPotionEffectIteration && activePotions.isEmpty()) {
            return Collections.emptySet();
        }
        return activePotions.keySet();
    }
}
