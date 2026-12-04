package dev.rdh.argentum.api.render.instancing;

import net.minecraft.client.Minecraft;
import org.embeddedt.embeddium.impl.gl.array.GlVertexArray;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.gl.buffer.GlBufferUsage;
import org.embeddedt.embeddium.impl.gl.buffer.GlMutableBuffer;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.tessellation.GlVertexArrayTessellation;
import org.embeddedt.embeddium.impl.gl.tessellation.TessellationBinding;
import org.lwjgl.opengl.ARBDrawInstanced;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Static geometry drawn as quads once per instance, with a stream buffer for the instance data. */
public final class InstancedGeometryBuffer {
    private final FloatBuffer vertices;
    private final GlVertexFormat vertexFormat;
    private final GlVertexFormat instanceFormat;
    private GlMutableBuffer vertexBuffer;
    private GlMutableBuffer instanceBuffer;
    private GlVertexArrayTessellation tessellation;

    public InstancedGeometryBuffer(FloatBuffer vertices, GlVertexFormat vertexFormat, GlVertexFormat instanceFormat) {
        this.vertices = vertices;
        this.vertexFormat = vertexFormat;
        this.instanceFormat = instanceFormat;
    }

    public FloatBuffer vertices() {
        return this.vertices;
    }

    /** Creates the GL objects and uploads the geometry, if not done already. */
    public void initialize(CommandList commandList) {
        if (this.tessellation != null) {
            return;
        }

        try {
            this.vertexBuffer = commandList.createMutableBuffer();
            this.instanceBuffer = commandList.createMutableBuffer();
            commandList.uploadData(this.vertexBuffer, MemoryUtil.memAddress(this.vertices), (long)this.vertices.remaining() * Float.BYTES, GlBufferUsage.STATIC_DRAW);
            this.tessellation = new GlVertexArrayTessellation(new GlVertexArray(), new TessellationBinding[]{
                    TessellationBinding.forVertexBuffer(this.vertexBuffer, this.vertexFormat),
                    TessellationBinding.forVertexBuffer(this.instanceBuffer, this.instanceFormat,
                            this.vertexFormat.getAttributes().size(), 1)
            });
            this.tessellation.init(commandList);
        } catch (RuntimeException exception) {
            this.delete(commandList);
            throw exception;
        }
    }

    /** Uploads {@code instances}, then draws. */
    public void draw(CommandList commandList, IntBuffer instances, int vertexCount, int instanceCount) {
        this.upload(commandList, instances);
        this.draw(commandList, vertexCount, instanceCount);
    }

    /** Replaces the instance data, initializing first if needed. */
    public void upload(CommandList commandList, IntBuffer instances) {
        this.initialize(commandList);
        commandList.uploadData(this.instanceBuffer, MemoryUtil.memAddress(instances), (long)instances.remaining() * Integer.BYTES, GlBufferUsage.STREAM_DRAW);
    }

    /** Draws the currently uploaded instances. */
    public void draw(CommandList commandList, int vertexCount, int instanceCount) {
        this.tessellation.bind(commandList);
        try {
            ARBDrawInstanced.glDrawArraysInstancedARB(GL11.GL_QUADS, 0, vertexCount, instanceCount);
        } finally {
            this.tessellation.unbind(commandList);
        }
    }

    /** Frees the GL objects. The buffer can be initialized again afterwards. */
    public void delete(CommandList commandList) {
        InstanceObserver observer = Minecraft.getInstance().argentum$getInstanceObserver();
        if (observer != null) {
            observer.deleted(this);
        }
        if (this.tessellation != null) {
            commandList.deleteTessellation(this.tessellation);
            this.tessellation = null;
        }
        if (this.vertexBuffer != null) {
            commandList.deleteBuffer(this.vertexBuffer);
            this.vertexBuffer = null;
        }
        if (this.instanceBuffer != null) {
            commandList.deleteBuffer(this.instanceBuffer);
            this.instanceBuffer = null;
        }
    }
}
