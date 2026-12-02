package dev.rdh.argentum.api.render.entity;

import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;

public final class NameTagBatching {
    private NameTagBatching() {
    }

    /**
     * Draws name tags rendered outside the entity pass as one batch. Each task should render a single name tag.
     * Must be called on the render thread only.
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
