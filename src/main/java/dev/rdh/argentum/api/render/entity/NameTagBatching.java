package dev.rdh.argentum.api.render.entity;

import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;

import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;

public final class NameTagBatching {
    private NameTagBatching() {
    }

    /**
     * Draws name tags rendered outside the entity pass as one batch, or directly when batching is unavailable.
     * Call on the render thread in {@code GL_MODELVIEW} mode with no shader program bound.
     * <p>
     * Each task draws one tag, starts from the world camera's model-view, and undoes its own transforms. Only
     * {@link GlStateManager} transforms and its depth, blend, alpha, cull and unit 0 texture state are captured; set
     * the tag's light inside the task with {@link GLX#multiTexCoord2f} on {@link GLX#GL_TEXTURE1}. Fog, projection
     * and lightmap state must not change during the batch. All backgrounds are drawn before any text, so
     * overlapping tags may layer differently than when drawn directly.
     */
    public static void batch(Iterable<? extends Runnable> tags) {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer == null || NameTagBatch.active() != null) {
            draw(tags);
            return;
        }
        NameTagBatch batch = renderer.getNameTagBatch();
        batch.begin(renderer.createChunkRenderMatrices().modelView());
        try {
            draw(tags);
        } catch (RuntimeException | Error exception) {
            batch.discard();
            throw exception;
        }
        batch.end();
    }

    /**
     * Runs {@code draw} directly in GL from inside a batched tag, for draws the batch can't capture. Anything batched
     * before it is drawn first, and {@code draw} must undo its own transforms and restore any GL state it changes
     * outside {@link GlStateManager}. Each call flushes the batch, so calling this for every tag loses most of the
     * batching.
     */
    public static void drawDirect(Runnable draw) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch == null) draw.run();
        else batch.drawDirect(draw);
    }

    private static void draw(Iterable<? extends Runnable> tags) {
        for (Runnable tag : tags) {
            NameTagBatch batch = NameTagBatch.active();
            if (batch == null) {
                tag.run();
                continue;
            }
            batch.enter();
            try {
                tag.run();
            } finally {
                batch.exit();
            }
        }
    }
}
