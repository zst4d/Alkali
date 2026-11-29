package com.imtasell.alkali.core;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.Mixins;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Forge coremod entry point.
 *
 * <p>Mixin has to be bootstrapped before any of the targeted Minecraft classes
 * are loaded, which is what a coremod guarantees. The config is registered here
 * as well so it applies even to a launcher that loads the coremod without the
 * {@code TweakClass}/{@code MixinConfigs} manifest entries of the released JAR.
 * The dev workspace selects it with {@code --mixin} instead, because this
 * constructor runs before Mixin's dev environment exists.</p>
 */
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.Name("Alkali Core")
@IFMLLoadingPlugin.SortingIndex(1001)
public final class AlkaliLoadingPlugin implements IFMLLoadingPlugin {

    public static final String MIXIN_CONFIG = "mixins.alkali.json";

    public AlkaliLoadingPlugin() {
        MixinBootstrap.init();
        Mixins.addConfiguration(MIXIN_CONFIG);
    }

    @Override
    public String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Nullable
    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
