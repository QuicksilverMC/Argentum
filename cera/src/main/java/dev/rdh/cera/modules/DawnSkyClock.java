package dev.rdh.cera.modules;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Optional bridge to PolyTime's signed tick selection; no dependency on PolyTime. */
final class DawnSkyClock {
    private DawnSkyClock() {}

    private record PolyTime(Method override, Method enabled, Method irl, Field instance, Method fast, Method time) {
        private static PolyTime find() {
            try {
                ClassLoader loader = DawnSkyClock.class.getClassLoader();
                Class<?> client = Class.forName("org.polyfrost.polytime.client.PolyTimeClient", false, loader);
                Class<?> config = Class.forName("org.polyfrost.polytime.client.PolyTimeConfig", false, loader);
                return new PolyTime(client.getMethod("getShouldOverride"), config.getMethod("isEnabled"), config.getMethod("isIrlTime"),
                        config.getField("INSTANCE"), config.getMethod("getFastTime"), config.getMethod("getTime"));
            } catch (ReflectiveOperationException | LinkageError | SecurityException ignored) {
                return null;
            }
        }
    }

    private static final class Holder {
        static final PolyTime API = PolyTime.find();
    }

    static int signedTime(int normalized) {
        if (normalized < 22700 || normalized >= 24000) return normalized;
        PolyTime api = Holder.API;
        if (api == null) return normalized;
        try {
            if (!Boolean.TRUE.equals(api.override.invoke(null)) || !Boolean.TRUE.equals(api.enabled.invoke(null))
                    || Boolean.TRUE.equals(api.irl.invoke(null))) return normalized;
            Object config = api.instance.get(null);
            if (Boolean.TRUE.equals(api.fast.invoke(config))) return normalized;
            int ticks = Math.round(((Number) api.time.invoke(config)).floatValue());
            return ticks >= -1300 && ticks < 0 && Math.floorMod(ticks, 24000) == normalized ? ticks : normalized;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return normalized;
        }
    }

    static float clampSignedFade(float fade, int time) {
        return time < 0 ? Math.max(0F, Math.min(1F, fade)) : fade;
    }
}
