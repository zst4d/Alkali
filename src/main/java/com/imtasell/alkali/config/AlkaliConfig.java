package com.imtasell.alkali.config;

import com.imtasell.alkali.Alkali;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.io.File;

/**
 * Forge 1.12.2 configuration.
 *
 * <p>One category per optimisation subsystem, one boolean per patch. Every value
 * is read through {@link Configuration#getBoolean}, which already falls back to
 * the supplied default when the entry is missing or unparsable, so a damaged
 * file degrades to "all optimisations enabled" rather than failing to start.</p>
 */
public final class AlkaliConfig {

    public static final String CATEGORY_WORLD = "world";
    public static final String CATEGORY_BLOCKS = "blocks";
    public static final String CATEGORY_ENTITIES = "entities";

    private static final String KEY_ENTITY_LIST_CLEANUP = "entityListCleanup";
    private static final String KEY_COLLISION_BOX_ALLOCATION = "collisionBoxAllocation";
    private static final String KEY_POTION_EFFECT_ITERATION = "potionEffectIteration";

    private static Configuration configuration;
    private static File configurationFile;

    private AlkaliConfig() {
    }

    /** Loads (or reloads) the configuration file. Safe to call more than once. */
    public static synchronized void load(File file) {
        configurationFile = file;

        try {
            if (configuration == null) {
                configuration = new Configuration(file);
            }
            configuration.load();
            readValues();
        } catch (RuntimeException e) {
            // A broken file must never stop the game from starting.
            log("Failed to read " + file + ", keeping current settings: " + e);
        } finally {
            if (configuration != null && configuration.hasChanged()) {
                configuration.save();
            }
        }
    }

    private static void readValues() {
        configuration.addCustomCategoryComment(CATEGORY_WORLD,
                "Optimisations that change how the world ticks entities and chunks.");

        Toggles.worldEntityListCleanup = configuration.getBoolean(
                KEY_ENTITY_LIST_CLEANUP,
                CATEGORY_WORLD,
                true,
                "World.updateEntities() sweeps the whole loaded-entity list with removeAll() every tick, "
                        + "even when no entity was unloaded. Skip that sweep when the unload list is empty. "
                        + "The result of the call is not used by vanilla, so behaviour is unchanged.");

        configuration.addCustomCategoryComment(CATEGORY_BLOCKS,
                "Optimisations for block and collision queries.");

        Toggles.blockCollisionBoxAllocation = configuration.getBoolean(
                KEY_COLLISION_BOX_ALLOCATION,
                CATEGORY_BLOCKS,
                true,
                "Block.addCollisionBoxToList() builds an offset AxisAlignedBB for every solid block in a "
                        + "collision query, then discards it when it does not intersect. Test the candidate "
                        + "box arithmetically first and only allocate when it really collides. The test is "
                        + "numerically identical to AxisAlignedBB.intersects().");

        configuration.addCustomCategoryComment(CATEGORY_ENTITIES,
                "Optimisations for entity ticking.");

        Toggles.entityPotionEffectIteration = configuration.getBoolean(
                KEY_POTION_EFFECT_ITERATION,
                CATEGORY_ENTITIES,
                true,
                "EntityLivingBase.updatePotionEffects() allocates an iterator over a HashMap key set on "
                        + "every tick, even for the vast majority of entities that have no active potion "
                        + "effects. Use the shared empty iterator in that case.");

        log("Configuration loaded from " + configurationFile);
    }

    /** Re-applies the configuration when it is edited through the Forge config GUI. */
    @SubscribeEvent
    public static void onConfigChanged(ConfigChangedEvent.OnConfigChangedEvent event) {
        if (Alkali.MOD_ID.equals(event.getModID())) {
            load(configurationFile);
            logSummary();
        }
    }

    /** Writes one line per optimisation so users can see what is actually active. */
    public static void logSummary() {
        log("Optimisations enabled: " + Toggles.enabledCount() + "/3");
        log("  [" + state(Toggles.worldEntityListCleanup) + "] world.entityListCleanup");
        log("  [" + state(Toggles.blockCollisionBoxAllocation) + "] blocks.collisionBoxAllocation");
        log("  [" + state(Toggles.entityPotionEffectIteration) + "] entities.potionEffectIteration");
    }

    private static String state(boolean enabled) {
        return enabled ? "on" : "off";
    }

    private static void log(String message) {
        if (Alkali.log() != null) {
            Alkali.log().info(message);
        }
    }
}
