package dev.rdh.argentum.api.render.instancing;

import dev.rdh.argentum.impl.render.entity.instancing.InstanceKind;
import dev.rdh.argentum.impl.render.entity.instancing.InstanceRenderPass;

/**
 * Sees each capture batch's instances as it is flushed, before Argentum draws them. Unlike
 * {@link InstanceDrawTarget}, it doesn't change how they are drawn. Callbacks run on the render thread.
 *
 * <p>Install with {@link dev.rdh.argentum.impl.ext.MinecraftExtension#argentum$setInstanceObserver}. Each nonempty
 * flush calls {@link #begin}, {@link #observe} once per geometry and pass, then {@link #end}.
 */
public interface InstanceObserver {
    /** Ints per instance record. */
    int STRIDE = 19;
    /**
     * Offset of the instance matrix within a record: 12 floats, the four columns of a 4x3 matrix mapping the
     * geometry's positions into world space relative to the entity render dispatcher's camera position.
     */
    int MATRIX = 0;
    /** Offset of the float effect time (the entity's age). */
    int EFFECT_TIME = 12;
    /** Offset of the packed light: block light in bits 0-7, sky light in bits 8-15, texture array layer in 16-23. */
    int LIGHT = 13;
    /** Offset of the RGBA8 color (red in the low byte). */
    int COLOR = 14;
    /** Offset of the RGBA8 overlay color. */
    int OVERLAY = 15;
    /**
     * Offset of a box's texture parameters, zero for geometry that is not a box: texture origin u, v as two
     * ushorts, then texture width, height as two ushorts, then box size x, y, z as three bytes.
     */
    int BOX = 16;

    default void begin() {
    }

    /**
     * @param pass the material/effect pass these instances draw in
     * @param kind the source category of the batch, as for {@link InstanceDrawTarget#beginDraw}
     * @param id the batch's source id, as for {@link InstanceDrawTarget#beginDraw}
     * @param geometry the geometry drawn once per instance; its identity is stable until {@link #deleted}, and its
     *                 vertices are quads laid out as in {@link ModelPartGeometry}
     * @param box whether {@code geometry} is the shared unit cube, which the instance matrix maps onto the box;
     *            texture coordinates then come from {@link #BOX}
     * @param instances {@code count} records of {@link #STRIDE} ints from index 0; only valid during this call
     * @param count the number of instances
     */
    void observe(InstanceRenderPass pass, InstanceKind kind, int id, InstancedGeometryBuffer geometry, boolean box,
                 int[] instances, int count);

    default void end() {
    }

    /** {@code geometry} has been deleted and will not be observed again. */
    default void deleted(InstancedGeometryBuffer geometry) {
    }
}
