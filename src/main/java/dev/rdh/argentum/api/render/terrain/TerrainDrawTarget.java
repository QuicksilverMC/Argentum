package dev.rdh.argentum.api.render.terrain;

import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.jetbrains.annotations.Nullable;

/**
 * Lets an external shader engine draw Argentum's terrain with its own program and vertex layout. Argentum still
 * compiles chunks, culls and submits draws, and applies each region's translation to model-view; the target owns the
 * program, framebuffer and camera matrices. Callbacks run on the render thread.
 *
 * <p>Install with {@link dev.rdh.argentum.impl.ext.MinecraftExtension#argentum$setTerrainDrawTarget}.
 * {@link #vertexType()} and {@link #hasShadowPass()} are read when chunk renderers are created, so reload them when
 * either changes.
 */
public interface TerrainDrawTarget {
    /** {@return the vertex layout to compile terrain with, or {@code null} for Argentum's} */
    @Nullable ChunkVertexType vertexType();

    /**
     * Sets up and enables the vertex attributes of {@link #vertexType()}. Called with a region's vertex and index
     * buffers bound; the target's program and framebuffer must stay bound.
     */
    void bindVertexAttributes();

    /** {@return whether to keep separate visibility lists for a shadow pass} */
    boolean hasShadowPass();

    /**
     * {@return whether terrain is being drawn into the shadow map} While true, Argentum uses the shadow visibility
     * lists and doesn't cull faces pointing away from the camera.
     */
    boolean isShadowPass();
}
