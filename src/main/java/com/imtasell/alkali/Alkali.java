package com.imtasell.alkali;

import com.imtasell.alkali.config.AlkaliConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.Logger;

/**
 * Mod entry point.
 *
 * <p>Alkali is a behaviour-preserving performance mod for Minecraft 1.12.2. All
 * actual optimisations live in {@code com.imtasell.alkali.mixin}; this class only
 * wires up configuration and logging. Nothing here touches client-only classes,
 * so the same JAR loads on a dedicated server, on a client and in singleplayer.</p>
 */
@Mod(
        modid = Alkali.MOD_ID,
        name = Alkali.MOD_NAME,
        version = Alkali.VERSION,
        acceptableRemoteVersions = "*",
        acceptedMinecraftVersions = "[1.12,1.13)",
        // Every 1.12.2 build from 2460 upwards is supported. Nothing in the mod uses
        // a Forge API newer than that; the build target is simply the newest build
        // ForgeGradle can still compile against. The floor is declared so an
        // unsupported build fails with Forge's own dependency message instead of a
        // mixin error.
        dependencies = "required-after:forge@[14.23.0.2460,)"
)
public final class Alkali {

    public static final String MOD_ID = "alkali";
    public static final String MOD_NAME = "Alkali";
    /** Keep in sync with {@code modVersion} in gradle.properties. */
    public static final String VERSION = "0.1.0";

    private static Logger logger = null;

    @Mod.EventHandler
    public void onPreInit(FMLPreInitializationEvent event) {
        logger = event.getModLog();
        AlkaliConfig.load(event.getSuggestedConfigurationFile());
        // Static @SubscribeEvent handlers; needed so config GUI edits apply live.
        MinecraftForge.EVENT_BUS.register(AlkaliConfig.class);
    }

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        AlkaliConfig.logSummary();
    }

    /**
     * @return the mod logger, or {@code null} before pre-initialization (mixins can
     *         run before the mod container exists).
     */
    public static Logger log() {
        return logger;
    }
}
