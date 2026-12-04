package dev.rdh.argentum.api.render.instancing;

import dev.rdh.argentum.impl.render.entity.instancing.InstanceKind;
import dev.rdh.argentum.impl.render.entity.instancing.InstanceRenderPass;

/**
 * Supplies the shader for captured entity, block entity, and dropped item batches. While active, Argentum expands
 * captured geometry into plain vertex, color, normal, and texture coordinate arrays instead of instancing. The target
 * owns the program and its uniforms; Argentum uploads geometry, binds textures, sets the pass's GL state, and draws.
 * Callbacks run on the render thread.
 *
 * <p>Install with {@link dev.rdh.argentum.impl.ext.MinecraftExtension#argentum$setInstanceDrawTarget}. Each nonempty
 * pass calls {@link #beginPass}, then {@link #beginDraw} before every draw, then {@link #endPass}.
 */
public interface InstanceDrawTarget {
    /** {@return whether to draw the capture batch that is starting through this target} */
    boolean active();

    /**
     * Binds shader state for {@code pass}, after Argentum has set its GL state. If this returns normally,
     * {@link #endPass} is called even if a draw fails; if it throws, it must undo its own changes.
     */
    void beginPass(InstanceRenderPass pass);

    /**
     * Updates per-source shader state before a draw; Argentum binds the texture afterwards. One draw may cover
     * many objects with the same source. IDs are vanilla's, not remapped by the shader engine.
     *
     * @param kind the source category, which determines how to interpret {@code id}
     * @param id the entity registry ID for entities and dropped items, or {@code (blockId << 4) | metadata}
     *           for block entities. Dropped items use the item-entity type, not the contained item's ID
     */
    void beginDraw(InstanceKind kind, int id);

    /** Undoes {@link #beginPass} and {@link #beginDraw}, including after a failed draw. */
    void endPass(InstanceRenderPass pass);
}
