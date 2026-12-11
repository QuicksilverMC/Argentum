package dev.rdh.argentum.impl.compat;

import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.opengl.WindowAlpha;

public final class PylonWindowAlpha {
    private static final boolean SUPPORTED = FabricLoader.getInstance().isModLoaded("pylon");

    private PylonWindowAlpha() {
    }

    public static void writeOpaque(Runnable draw) {
        if (SUPPORTED) {
            WindowAlpha.writeOpaque(draw);
        } else {
            draw.run();
        }
    }
}
