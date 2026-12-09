package dev.rdh.cera.modules.shaders;

/** Tracks nested name-tag draws on the render thread. */
public final class NameTagRenderContext {
    private static int depth;

    private NameTagRenderContext() {}

    public static void enter() { depth++; }
    public static void exit() { depth--; }
    public static boolean isActive() { return depth > 0; }
}
