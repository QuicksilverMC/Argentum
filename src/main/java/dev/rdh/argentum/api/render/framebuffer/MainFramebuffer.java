package dev.rdh.argentum.api.render.framebuffer;

import net.minecraft.client.Minecraft;

/**
 * With direct rendering, most frames skip Minecraft's main render target and draw straight to the window. Code that
 * reads the main render target, such as screenshot tools, should use these methods. Render thread only.
 */
public final class MainFramebuffer {
    private MainFramebuffer() {
    }

    /**
     * @return whether the frame being rendered skips the main render target
     */
    public static boolean isRenderingDirect() {
        return Minecraft.getInstance().argentum$isRenderingDirect();
    }

    /**
     * Makes only the next frame render into the main render target.
     */
    public static void request() {
        Minecraft.getInstance().argentum$requestFramebuffer();
    }

    /**
     * Makes the next frame render into the main render target, then runs {@code task} after that frame is drawn and
     * before it is shown, with the default framebuffer bound.
     */
    public static void runAfterFramebufferFrame(Runnable task) {
        Minecraft.getInstance().argentum$runAfterFramebufferFrame(task);
    }

}
