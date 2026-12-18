package dev.rdh.argentum.api.render.instancing;

import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import dev.rdh.argentum.mixin.features.model.instancing.BoxAccessor;
import dev.rdh.argentum.mixin.features.model.instancing.PolygonAccessor;
import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.Polygon;
import net.minecraft.client.render.model.Vertex;
import net.minecraft.resource.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.util.function.Function;

/**
 * A model part baked into quads, 12 floats per vertex: position, texture uv, normal, then RGBA color (all white).
 *
 * @param vertices    the vertex data, ready to read
 * @param vertexCount the number of vertices
 * @param doubleSided whether baked skulls also draw the back of each quad. If {@code false}, the geometry must be
 *                    closed, with each quad wound counter-clockwise from outside
 */
public record ModelPartGeometry(FloatBuffer vertices, int vertexCount, boolean doubleSided) {
    /** Double-sided geometry. */
    public ModelPartGeometry(FloatBuffer vertices, int vertexCount) {
        this(vertices, vertexCount, true);
    }

    /**
     * Returned by a geometry source when its geometry is not ready yet. Until it is, baked skulls draw the part
     * dynamically and instanced entities draw the part's own boxes.
     */
    public static final ModelPartGeometry PENDING = new ModelPartGeometry(BufferUtils.createFloatBuffer(0), 0);

    /**
     * Replaces the boxes of {@code part} with geometry from {@code source}, keyed by the texture the part is drawn with.
     * The source returns {@code null} to keep the part's own boxes, or {@link #PENDING} while its geometry is loading.
     * Positions are in model units (pixels), as {@code create(part, 1.0F)} returns them; Argentum applies the part's render scale.
     * <p>
     * The source only applies where Argentum draws the part itself: instanced entities and baked skulls.
     * Everywhere else the part renders through {@link ModelPart#render}, so draw the geometry there as you would
     * without Argentum.
     * <p>
     * Return the same instance for the same geometry. Each distinct instance gets its own GPU buffer, which is kept
     * until it is passed to {@link #release}.
     * <p>
     * The source is called on the render thread and on section-build worker threads, so it must be thread-safe.
     * Skull geometry is only baked into sections when its texture uv stays within the texture (0 to 1), with v within
     * the head rows (0 to 0.25) for player heads; other geometry is drawn dynamically.
     * <p>
     * Call on the render thread. Skulls that were baked with other geometry keep it until their section rebuilds;
     * return {@link #PENDING} while geometry is not ready so a skull is rebuilt once it is.
     *
     * @param source the geometry source, or {@code null} to draw the part's own boxes
     */
    public static void setSource(ModelPart part, @Nullable Function<Identifier, ModelPartGeometry> source) {
        part.argentum$setGeometrySource(source);
    }

    /**
     * Frees the GPU buffers made for {@code geometry} once the current frame is drawn. Must be called on the render thread.
     */
    public static void release(ModelPartGeometry geometry) {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer != null) {
            renderer.getModelInstancer().release(geometry);
        }
    }

    /** {@return {@code part}'s boxes, with positions multiplied by {@code scale}} */
    public static ModelPartGeometry create(ModelPart part, float scale) {
        int vertexCount = 0;
        for (Box box : part.boxes) {
            for (Polygon polygon : ((BoxAccessor)box).celeritas$getFaces()) {
                vertexCount += polygon.vertices.length;
            }
        }
        FloatBuffer vertices = BufferUtils.createFloatBuffer(vertexCount * 12);
        for (Box box : part.boxes) {
            for (Polygon polygon : ((BoxAccessor)box).celeritas$getFaces()) {
                putPolygon(vertices, polygon, scale);
            }
        }
        return new ModelPartGeometry(vertices.flip(), vertexCount);
    }

    private static void putPolygon(FloatBuffer output, Polygon polygon, float scale) {
        Vertex[] vertices = polygon.vertices;
        float ax = (float)(vertices[0].pos.x - vertices[1].pos.x);
        float ay = (float)(vertices[0].pos.y - vertices[1].pos.y);
        float az = (float)(vertices[0].pos.z - vertices[1].pos.z);
        float bx = (float)(vertices[2].pos.x - vertices[1].pos.x);
        float by = (float)(vertices[2].pos.y - vertices[1].pos.y);
        float bz = (float)(vertices[2].pos.z - vertices[1].pos.z);
        float nx = by * az - bz * ay;
        float ny = bz * ax - bx * az;
        float nz = bx * ay - by * ax;
        float inverseLength = 1.0F / (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (((PolygonAccessor)polygon).celeritas$isNormalFlipped()) {
            inverseLength = -inverseLength;
        }
        nx *= inverseLength;
        ny *= inverseLength;
        nz *= inverseLength;
        for (Vertex vertex : vertices) {
            output.put((float)vertex.pos.x * scale).put((float)vertex.pos.y * scale)
                    .put((float)vertex.pos.z * scale).put(vertex.u).put(vertex.v)
                    .put(nx).put(ny).put(nz).put(1.0F).put(1.0F).put(1.0F).put(1.0F);
        }
    }
}
