package dev.rdh.argentum.api.render.entity;

import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;

public final class NameTagBatching {
    private static final FloatBuffer MODEL_VIEW = BufferUtils.createFloatBuffer(16);
    private static final Matrix4f CAMERA = new Matrix4f();

    private NameTagBatching() {
    }

    /**
     * Draws name tags rendered outside the entity pass as one batch. Tags are captured while the tasks run and
     * drawn together after the last one. When batching is unavailable, the tasks run as plain unbatched draws.
     * <p>
     * Contract, which callers must follow:
     * <ul>
     *     <li>Call on the render thread, in {@code GL_MODELVIEW} matrix mode, with no shader program bound. The
     *     current model-view matrix is read once here and is the base every task starts from.</li>
     *     <li>Each task draws one name tag and is state-neutral: it restores every matrix push and transform it
     *     makes, so the next task starts from the same model-view.</li>
     *     <li>Transform only through {@link GlStateManager}. Raw {@code GL11} matrix calls are not seen.</li>
     *     <li>Set the tag's light inside the task with {@link GLX#multiTexCoord2f} on {@link GLX#GL_TEXTURE1}.
     *     Light set before the batch is not picked up.</li>
     *     <li>Do not change fog, the projection matrix, the matrix mode, lightmap enable state, or the texture bound
     *     on {@link GLX#GL_TEXTURE1} in a task, even temporarily. Tags are drawn with the state and lightmap
     *     texture current after the last task.</li>
     *     <li>Tags are drawn pass by pass, not in task order: all backgrounds are drawn before any text. Where
     *     blended tags overlap, a later tag's background may land behind an earlier tag's text.</li>
     *     <li>Do not change scissor, stencil, viewport, color mask, or any other GL state not set through
     *     {@link GlStateManager}'s depth, blend, alpha, cull, and texture calls on {@link GLX#GL_TEXTURE0}, even
     *     if the task restores it. Deferred tags do not see it.</li>
     * </ul>
     * Uses outside this contract are not supported.
     */
    public static void batch(Iterable<? extends Runnable> tags) {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer == null || NameTagBatch.active() != null) {
            draw(tags);
            return;
        }
        NameTagBatch batch = renderer.getNameTagBatch();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODEL_VIEW);
        batch.begin(CAMERA.set(MODEL_VIEW));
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
