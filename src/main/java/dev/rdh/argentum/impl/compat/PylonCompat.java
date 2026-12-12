package dev.rdh.argentum.impl.compat;

import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import org.lwjgl.opengl.WindowAlpha;
import org.lwjgl.system.Platform;
import pl.tomgirl.pylon.window.DisplaySdl;
import pl.tomgirl.pylon.window.DisplaySdl.FullscreenMode;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.config.ArgentumConfig;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;
import java.util.stream.Stream;

public final class PylonCompat {
    public static final boolean SUPPORTED = FabricLoader.getInstance().isModLoaded("pylon");
    public static final boolean OVERHANGING_SUPPORTED = SUPPORTED && Platform.get() == Platform.WINDOWS;

    private PylonCompat() {
    }

    public static boolean syncFullscreen() {
        if (!SUPPORTED) return false;
        FullscreenMode fullscreenMode = switch (Argentum.CONFIG.fullscreenMode.fallback()) {
            case BORDERLESS -> FullscreenMode.BORDERLESS;
            case OVERHANG -> FullscreenMode.OVERHANG;
            case EXCLUSIVE -> FullscreenMode.EXCLUSIVE;
        };
        DisplayMode mode = configuredDisplayMode(Argentum.CONFIG);
        DisplaySdl display = DisplaySdl.instance();
        boolean changed = display.getFullscreenMode() == fullscreenMode
                && fullscreenMode == FullscreenMode.EXCLUSIVE
                && !Objects.equals(display.getFullscreenDisplayMode(), mode);
        display.setFullscreenDisplayMode(mode);
        display.setFullscreenMode(fullscreenMode);
        return changed;
    }

    public static void reenterFullscreen() {
        Display.setFullscreen(false);
        Display.setFullscreen(true);
    }

    public static DisplayMode configuredDisplayMode(ArgentumConfig config) {
        return config.fullscreenWidth > 0
                ? new DisplayMode(config.fullscreenWidth, config.fullscreenHeight, 0, config.fullscreenRefreshRate)
                : null;
    }

    public static DisplayMode[] displayModes() {
        DisplayMode[] available;
        try {
            available = Display.getAvailableDisplayModes();
        } catch (IllegalStateException e) {
            available = new DisplayMode[0];
        }
        DisplayMode configured = configuredDisplayMode(Argentum.CONFIG);
        return Stream.concat(Arrays.stream(available), configured != null ? Stream.of(configured) : Stream.empty())
                .map(mode -> new DisplayMode(mode.getWidth(), mode.getHeight(), 0, mode.getFrequency()))
                .distinct()
                .sorted(Comparator.comparingInt(DisplayMode::getWidth)
                        .thenComparingInt(DisplayMode::getHeight)
                        .thenComparingInt(DisplayMode::getFrequency))
                .toArray(DisplayMode[]::new);
    }

    public static void writeOpaque(Runnable draw) {
        if (SUPPORTED) {
            WindowAlpha.writeOpaque(draw);
        } else {
            draw.run();
        }
    }
}
