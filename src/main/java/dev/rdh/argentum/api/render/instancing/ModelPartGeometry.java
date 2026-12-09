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
 */
public record ModelPartGeometry(FloatBuffer vertices, int vertexCount) {
    public static final ModelPartGeometry PENDING = new ModelPartGeometry(BufferUtils.createFloatBuffer(0), 0);

    public static void setSource(ModelPart part, @Nullable Function<Identifier, ModelPartGeometry> source) {
        part.argentum$setGeometrySource(source);
    }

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
