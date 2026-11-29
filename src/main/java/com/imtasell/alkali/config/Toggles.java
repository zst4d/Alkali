package com.imtasell.alkali.config;

/**
 * Live switches for every optimisation Alkali ships.
 *
 * <p>The fields are {@code volatile} and read at the point of use, so a change
 * through the Forge configuration GUI takes effect without restarting the game
 * (see {@link AlkaliConfig}). They default to {@code true} so the mod behaves
 * identically even before the configuration file is loaded.</p>
 */
public final class Toggles {

    /** {@code World#updateEntities}: skip the entity list sweep when nothing was unloaded. */
    public static volatile boolean worldEntityListCleanup = true;

    /** {@code Block#addCollisionBoxToList}: test before allocating the offset box. */
    public static volatile boolean blockCollisionBoxAllocation = true;

    /** {@code EntityLivingBase#updatePotionEffects}: skip iterator allocation when no effects are active. */
    public static volatile boolean entityPotionEffectIteration = true;

    private Toggles() {
    }

    /** @return the number of optimisations that are currently enabled. */
    public static int enabledCount() {
        int count = 0;
        if (worldEntityListCleanup) {
            count++;
        }
        if (blockCollisionBoxAllocation) {
            count++;
        }
        if (entityPotionEffectIteration) {
            count++;
        }
        return count;
    }
}
