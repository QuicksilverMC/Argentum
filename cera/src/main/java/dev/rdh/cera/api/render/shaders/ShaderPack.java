package dev.rdh.cera.api.render.shaders;

import com.ventooth.swansong.shader.StateGraph.Stack;
import dev.rdh.cera.modules.shaders.ShaderRender;

/**
 * Sets up shader pack state for drawing untextured geometry. Without an active shader pack, the methods do nothing.
 * Render thread only.
 */
public final class ShaderPack {
    private static int outlineDepth;

    private ShaderPack() {
    }

    /** {@return whether a shader pack is drawing the world} */
    public static boolean isActive() {
        return ShaderRender.isManaged();
    }

    /** {@return whether the shader pack's shadow pass is being drawn} */
    public static boolean isShadowPass() {
        return ShaderRender.isManaged() && ShaderRender.isShadowPass();
    }

    /**
     * Switches to the program vanilla draws hitboxes with, binds a white texture and sets full brightness, for
     * untextured lines and shapes. Call {@link #endOutline()} after drawing.
     */
    public static void beginOutline() {
        if (!ShaderRender.isManaged()) return;
        ShaderRender.push(Stack.AABBOutline);
        ShaderRender.bindWhiteTexture();
        ShaderRender.fullBrightLightmap();
        outlineDepth++;
    }

    /** Switches back to the program that was active before {@link #beginOutline()}. */
    public static void endOutline() {
        if (outlineDepth == 0) return;
        outlineDepth--;
        ShaderRender.pop(Stack.AABBOutline);
    }

    /**
     * Clears the entity tint, binds a white texture and sets full brightness for drawing untextured translucent
     * geometry during the entity pass. No cleanup call is needed.
     */
    public static void prepareEntityFill() {
        if (!ShaderRender.isManaged()) return;
        ShaderRender.resetEntityColor();
        ShaderRender.bindWhiteTexture();
        ShaderRender.fullBrightLightmap();
    }

    /** Binds a white texture so untextured quads draw in their vertex color, keeping the current lighting. */
    public static void bindWhiteTexture() {
        if (ShaderRender.isManaged()) ShaderRender.bindWhiteTexture();
    }
}
