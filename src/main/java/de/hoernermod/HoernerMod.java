package de.hoernermod;

import de.hoernermod.effect.Effects;
import net.fabricmc.api.ModInitializer;

public final class HoernerMod implements ModInitializer {
    public static final String ID = "hoernermod";

    @Override
    public void onInitialize() {
        ModItems.register();
        Effects.register();
    }
}
