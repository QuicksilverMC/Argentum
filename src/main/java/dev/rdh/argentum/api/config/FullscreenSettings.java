package dev.rdh.argentum.api.config;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.config.ArgentumConfig.FullscreenMode;

public final class FullscreenSettings {
    private FullscreenSettings() {
    }

    public static boolean isExclusive() {
        return Argentum.config().fullscreenMode == FullscreenMode.EXCLUSIVE;
    }

    public static void setExclusive(boolean exclusive) {
        if (isExclusive() == exclusive) return;
        Argentum.CONFIG.fullscreenMode = exclusive ? FullscreenMode.EXCLUSIVE : FullscreenMode.BORDERLESS;
        Argentum.CONFIG_STORAGE.save();
    }
}
