package dev.rdh.argentum.impl.render.entity;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.gui.font.FontSet;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import dev.rdh.argentum.mixin.features.model.BufferBuilderAccessor;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.BufferUploader;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.VertexFormat;
import net.minecraft.resource.Identifier;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class NameTagBatch {
    private static final int STACK_SIZE = 32;
    private static final VertexFormat FORMAT = DefaultVertexFormat.PARTICLE;
    private static final int STRIDE = FORMAT.getIntSize();
    private static final int TEXT_STRIDE = DefaultVertexFormat.POSITION_TEX_COLOR.getIntSize();
    private static final int DECORATION_STRIDE = DefaultVertexFormat.POSITION_COLOR.getIntSize();
    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
    private static final int ALPHA_SHIFT = LITTLE_ENDIAN ? 24 : 0;
    private static final Comparator<Pass> ORDER = Comparator.comparingInt(Pass::order);

    private final Matrix4fStack matrices = new Matrix4fStack(STACK_SIZE);
    private final Matrix4f multiplied = new Matrix4f();
    private final Vector3f position = new Vector3f();
    private int[] vertices = new int[256 * STRIDE];
    private int[] source = new int[256 * TEXT_STRIDE];
    private Identifier lastLocation;
    private int lastTexture;
    private final List<Pass> passes = new ArrayList<>();
    private final BufferUploader uploader = new BufferUploader();
    private final NameTagInstancing instancing = new NameTagInstancing();
    private static final int BACKGROUNDS = 512;
    private final Object2ObjectOpenHashMap<BackgroundKey, CachedQuads> backgrounds = new Object2ObjectOpenHashMap<>();
    private final BackgroundKey backgroundKey = new BackgroundKey();
    private int[] backgroundText = new int[16 * TEXT_STRIDE];
    private Matrix4fc camera;
    private boolean active;
    private int depth;
    private int pushes;
    private int matrixMode;
    private boolean lost;
    private int passCount;
    private float lightU = 240.0F;
    private float lightV = 240.0F;

    // while a tag is captured, its gl state and matrix calls will only reach glsm's cache and the mirrored stack
    // this only flushes and texture unit changes load them into gl, so a mod drawing raw gl inside a tag will break
    private boolean deferring;
    private boolean loaded;
    private boolean underflowed;
    private int[] deferredCaps = new int[8];
    private boolean[] capsBefore = new boolean[8];
    private boolean[] capsAfter = new boolean[8];
    private int deferredCapCount;
    private boolean maskDeferred;
    private boolean maskBefore;
    private boolean maskAfter;
    private final float[] colorBefore = new float[4];
    private boolean normalDeferred;
    private float normalX;
    private float normalY;
    private float normalZ;
    private final FloatBuffer matrixBuffer = BufferUtils.createFloatBuffer(16);

    public static NameTagBatch active() {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        NameTagBatch batch = renderer == null ? null : renderer.getNameTagBatch();
        return batch != null && batch.active ? batch : null;
    }

    public static NameTagBatch capturing() {
        NameTagBatch batch = active();
        return batch != null && batch.depth > 0 ? batch : null;
    }

    public void begin(Matrix4fc camera) {
        this.discard();
        this.camera = camera;
        this.lastLocation = null;
        this.active = Argentum.CONFIG.nameTagBatching && Argentum.CONFIG.fontBatching;
        this.instancing.beginFrame();
    }

    public void end() {
        this.flush();
        this.active = false;
    }

    public void discard() {
        for (int i = 0; i < this.passCount; i++) {
            BufferBuilder buffer = this.passes.get(i).buffer;
            buffer.end();
            buffer.clear();
            this.passes.get(i).refCount = 0;
        }
        this.instancing.discardTags();
        this.passCount = 0;
        this.depth = 0;
        this.active = false;
        this.deferring = false;
        this.loaded = false;
    }

    public void enter() {
        if (this.depth++ == 0) {
            this.matrices.clear().set(this.camera);
            this.pushes = 0;
            this.matrixMode = GL11.GL_MODELVIEW;
            this.lost = false;
            this.deferring = true;
            this.loaded = false;
            this.underflowed = false;
            this.deferredCapCount = 0;
            this.maskDeferred = false;
            this.normalDeferred = false;
            GlStateManager.Color color = GlStateManager.COLOR;
            this.colorBefore[0] = color.r;
            this.colorBefore[1] = color.g;
            this.colorBefore[2] = color.b;
            this.colorBefore[3] = color.a;
        }
    }

    public void exit() {
        if (--this.depth > 0) return;
        if (this.deferring) this.applyDeferred();
        this.deferring = false;
        if (this.loaded && !this.underflowed) this.inModelView(GL11::glPopMatrix);
        this.loaded = false;
    }

    public boolean defers() {
        return this.depth > 0 && this.deferring;
    }

    public void deferCap(int cap, boolean enabled) {
        for (int i = 0; i < this.deferredCapCount; i++) {
            if (this.deferredCaps[i] == cap) {
                this.capsAfter[i] = enabled;
                return;
            }
        }
        if (this.deferredCapCount == this.deferredCaps.length) {
            this.deferredCaps = Arrays.copyOf(this.deferredCaps, this.deferredCapCount * 2);
            this.capsBefore = Arrays.copyOf(this.capsBefore, this.deferredCapCount * 2);
            this.capsAfter = Arrays.copyOf(this.capsAfter, this.deferredCapCount * 2);
        }
        this.deferredCaps[this.deferredCapCount] = cap;
        this.capsBefore[this.deferredCapCount] = !enabled;
        this.capsAfter[this.deferredCapCount++] = enabled;
    }

    public void deferDepthMask(boolean mask) {
        if (!this.maskDeferred) this.maskBefore = !mask;
        this.maskDeferred = true;
        this.maskAfter = mask;
    }

    public void deferNormal(float x, float y, float z) {
        this.normalDeferred = true;
        this.normalX = x;
        this.normalY = y;
        this.normalZ = z;
    }

    // GL takes the tag's state and matrix, for a draw the batch can't capture
    public void load() {
        if (this.depth == 0) return;
        if (this.deferring) {
            this.applyDeferred();
            this.deferring = false;
        }
        if (!this.loaded) {
            this.inModelView(() -> {
                GL11.glPushMatrix();
                this.loadMatrix();
            });
            this.loaded = true;
        }
    }

    private void applyDeferred() {
        for (int i = 0; i < this.deferredCapCount; i++) {
            if (this.capsBefore[i] == this.capsAfter[i]) continue;
            if (this.capsAfter[i]) GL11.glEnable(this.deferredCaps[i]);
            else GL11.glDisable(this.deferredCaps[i]);
        }
        this.deferredCapCount = 0;
        if (this.maskDeferred && this.maskBefore != this.maskAfter) GL11.glDepthMask(this.maskAfter);
        this.maskDeferred = false;
        GlStateManager.Color color = GlStateManager.COLOR;
        if (color.r != this.colorBefore[0] || color.g != this.colorBefore[1] || color.b != this.colorBefore[2] || color.a != this.colorBefore[3]) {
            GL11.glColor4f(color.r, color.g, color.b, color.a);
        }
        if (this.normalDeferred) GL11.glNormal3f(this.normalX, this.normalY, this.normalZ);
        this.normalDeferred = false;
    }

    private void inModelView(Runnable action) {
        if (this.matrixMode != GL11.GL_MODELVIEW) GL11.glMatrixMode(GL11.GL_MODELVIEW);
        action.run();
        if (this.matrixMode != GL11.GL_MODELVIEW) GL11.glMatrixMode(this.matrixMode);
    }

    private void loadMatrix() {
        GL11.glLoadMatrix(this.matrices.get(this.matrixBuffer));
    }

    // after a mirrored change: whether GL's own call can be skipped
    private boolean mirrored() {
        if (this.loaded) this.loadMatrix();
        return true;
    }

    public void setLight(float u, float v) {
        this.lightU = u;
        this.lightV = v;
    }

    public void matrixMode(int mode) {
        this.matrixMode = mode;
    }

    // these return whether GL's own call can be skipped: the mirrored stack holds the tag's matrix
    public boolean pushMatrix() {
        if (!this.tracks()) return false;
        if (this.pushes == STACK_SIZE - 1) {
            this.load();
            this.lost = true;
            return false;
        }
        this.matrices.pushMatrix();
        this.pushes++;
        return true;
    }

    public boolean popMatrix() {
        if (!this.tracks()) return false;
        if (this.pushes == 0) {
            this.load();
            this.lost = true;
            this.underflowed = true;
            return false;
        }
        this.matrices.popMatrix();
        this.pushes--;
        return this.mirrored();
    }

    public boolean loadIdentity() {
        if (!this.tracks()) return false;
        this.matrices.identity();
        return this.mirrored();
    }

    public boolean translate(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.translate(x, y, z);
        return this.mirrored();
    }

    public boolean rotate(float angle, float x, float y, float z) {
        if (!this.tracks()) return false;
        float length = (float)Math.sqrt(x * x + y * y + z * z);
        if (length != 0.0F) this.matrices.rotate((float)Math.toRadians(angle), x / length, y / length, z / length);
        return this.mirrored();
    }

    public boolean scale(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.scale(x, y, z);
        return this.mirrored();
    }

    public boolean multiply(FloatBuffer matrix) {
        if (!this.tracks()) return false;
        this.matrices.mul(this.multiplied.set(matrix));
        return this.mirrored();
    }

    public boolean canCaptureText() {
        return this.canCapture(true);
    }

    public void text(Identifier location, int[] vertices, int length, float x, float y, int alpha) {
        boolean textured = location != null;
        Pass pass = this.pass(textured ? this.texture(location) : 0);
        int stride = textured ? TEXT_STRIDE : DECORATION_STRIDE;
        int color = textured ? 5 : 3;
        Matrix4fc matrix = this.matrices;
        float m00 = matrix.m00(), m01 = matrix.m01(), m02 = matrix.m02();
        float m10 = matrix.m10(), m11 = matrix.m11(), m12 = matrix.m12();
        float m30 = matrix.m30() + m00 * x + m10 * y;
        float m31 = matrix.m31() + m01 * x + m11 * y;
        float m32 = matrix.m32() + m02 * x + m12 * y;
        int alphaBits = alpha << ALPHA_SHIFT;
        int alphaMask = ~(0xFF << ALPHA_SHIFT);
        int light = this.packedLight();
        int count = length / stride;
        int[] out = this.vertices(count);
        for (int vertex = 0; vertex < count; vertex++) {
            int from = vertex * stride;
            int to = vertex * STRIDE;
            float vx = Float.intBitsToFloat(vertices[from]);
            float vy = Float.intBitsToFloat(vertices[from + 1]);
            out[to] = Float.floatToRawIntBits(m00 * vx + m10 * vy + m30);
            out[to + 1] = Float.floatToRawIntBits(m01 * vx + m11 * vy + m31);
            out[to + 2] = Float.floatToRawIntBits(m02 * vx + m12 * vy + m32);
            out[to + 3] = textured ? vertices[from + 3] : 0;
            out[to + 4] = textured ? vertices[from + 4] : 0;
            out[to + 5] = vertices[from + color] & alphaMask | alphaBits;
            out[to + 6] = light;
        }
        pass.buffer.argentum$appendVertices(out, count * STRIDE);
    }

    public void text(Identifier location, int[] vertices, int length, float x, float y, int alpha, CachedQuads cached) {
        if (location != null && this.canInstance()) {
            Pass pass = this.pass(this.texture(location));
            if (pass.instanceable()) {
                int base = this.instancing.quads(cached, vertices, length);
                int tag = base < 0 ? -1 : this.instancing.tag(this.matrices, x, y, (int)this.lightU & 0xFFFF, (int)this.lightV & 0xFFFF);
                if (tag >= 0) {
                    pass.refs(base, length / TEXT_STRIDE / 4, tag, alpha);
                    return;
                }
            }
        }
        this.text(location, vertices, length, x, y, alpha);
    }

    public void text(Identifier location, IntBuffer vertices, int alpha) {
        int length = vertices.remaining();
        if (this.source.length < length) this.source = new int[length];
        vertices.get(this.source, 0, length);
        this.text(location, this.source, length, 0.0F, 0.0F, alpha);
    }

    public boolean capture(BufferBuilder buffer) {
        VertexFormat format = buffer.getFormat();
        boolean textured = DefaultVertexFormat.POSITION_TEX_COLOR.equals(format);
        if (buffer.getDrawMode() != GL11.GL_QUADS || !textured && !DefaultVertexFormat.POSITION_COLOR.equals(format)
                || !this.canCapture(textured)) {
            this.flush();
            return false;
        }

        buffer.end();
        if (buffer.getVertexCount() >= 4 && (textured || !this.background(buffer))) {
            this.quads(this.pass(textured ? GlStateManager.TEXTURES[0].texture : 0), buffer, textured);
        }
        buffer.clear();
        return true;
    }

    private boolean canInstance() {
        return this.instancing.available();
    }

    private boolean background(BufferBuilder buffer) {
        if (!this.canInstance()) return false;
        int count = buffer.getVertexCount();
        if (count % 4 != 0) return false;
        int length = count * DECORATION_STRIDE;
        if (this.source.length < length) this.source = new int[length];
        ((BufferBuilderAccessor) buffer).argentum$getIntBuffer().get(0, this.source, 0, length);
        int alpha = -1;
        for (int vertex = 0; vertex < count; vertex++) {
            int from = vertex * DECORATION_STRIDE;
            int vertexAlpha = this.source[from + 3] >>> ALPHA_SHIFT & 0xFF;
            if (Float.intBitsToFloat(this.source[from + 2]) != 0.0F || alpha != -1 && vertexAlpha != alpha) return false;
            alpha = vertexAlpha;
        }

        CachedQuads cached = this.backgrounds.get(this.backgroundKey.set(this.source, length));
        if (cached == null) {
            if (this.backgrounds.size() == BACKGROUNDS) this.backgrounds.clear();
            cached = new CachedQuads();
            this.backgrounds.put(new BackgroundKey().set(Arrays.copyOf(this.source, length), length), cached);
        }

        TextRenderer textRenderer = Minecraft.getInstance().textRenderer;
        Identifier white = textRenderer.argentum$getBatcher().fonts().whitePage(null, textRenderer.getUnicode());
        int uv = Float.floatToRawIntBits(FontSet.whiteUv());
        int[] text = this.backgroundText.length < count * TEXT_STRIDE ? this.backgroundText = new int[count * TEXT_STRIDE] : this.backgroundText;
        for (int vertex = 0; vertex < count; vertex++) {
            int from = vertex * DECORATION_STRIDE;
            int to = vertex * TEXT_STRIDE;
            text[to] = this.source[from];
            text[to + 1] = this.source[from + 1];
            text[to + 2] = this.source[from + 2];
            text[to + 3] = uv;
            text[to + 4] = uv;
            text[to + 5] = this.source[from + 3];
        }
        this.text(white, text, count * TEXT_STRIDE, 0.0F, 0.0F, alpha, cached);
        return true;
    }

    private static final class BackgroundKey {
        private int[] vertices;
        private int length;
        private int hash;

        private BackgroundKey set(int[] vertices, int length) {
            this.vertices = vertices;
            this.length = length;
            int hash = length;
            for (int i = 0; i < length; i++) hash = 31 * hash + vertices[i];
            this.hash = hash;
            return this;
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof BackgroundKey key && key.length == this.length
                    && Arrays.equals(key.vertices, 0, key.length, this.vertices, 0, this.length);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }
    }

    public void flush() {
        this.load();
        if (this.passCount == 0) return;

        GlStateManager.Depth depth = GlStateManager.DEPTH;
        GlStateManager.Blend blend = GlStateManager.BLEND;
        GlStateManager.Alpha alpha = GlStateManager.ALPHA_TEST;
        GlStateManager.Color color = GlStateManager.COLOR;
        boolean depthTest = depth.state.enabled;
        boolean depthMask = depth.mask;
        int depthFunc = depth.func;
        boolean blending = blend.state.enabled;
        int sourceRgb = blend.sfactorRGB;
        int destinationRgb = blend.dfactorRGB;
        int sourceAlpha = blend.sfactorAlpha;
        int destinationAlpha = blend.dfactorAlpha;
        boolean alphaTest = alpha.state.enabled;
        int alphaFunc = alpha.func;
        float alphaRef = alpha.ref;
        boolean cull = GlStateManager.CULL.state.enabled;
        boolean lighting = GlStateManager.LIGHTING.enabled;
        float red = color.r;
        float green = color.g;
        float blue = color.b;
        float opacity = color.a;
        int unit = GlStateManager.texture;
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        boolean texture = GlStateManager.TEXTURES[0].state.enabled;
        int boundTexture = GlStateManager.TEXTURES[0].texture;
        int matrixMode = this.depth > 0 ? this.matrixMode : GL11.GL_MODELVIEW;

        if (matrixMode != GL11.GL_MODELVIEW) GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GlStateManager.disableLighting();
        this.passes.subList(0, this.passCount).sort(ORDER);
        boolean instanced = this.instancing.hasTags() && this.beginInstancing();
        try {
            for (int i = 0; i < this.passCount; i++) {
                Pass pass = this.passes.get(i);
                pass.apply();
                pass.buffer.end();
                this.uploader.end(pass.buffer);
                if (instanced && pass.refCount > 0) this.drawInstances(pass);
                pass.refCount = 0;
            }
        } finally {
            if (instanced) this.instancing.end();
            this.instancing.discardTags();
        }
        this.passCount = 0;
        GL11.glPopMatrix();
        if (matrixMode != GL11.GL_MODELVIEW) GL11.glMatrixMode(matrixMode);

        Pass.setDepth(depthTest, depthMask, depthFunc);
        Pass.setBlend(blending, sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
        Pass.setAlpha(alphaTest, alphaFunc, alphaRef);
        Pass.setCull(cull);
        if (lighting) GlStateManager.enableLighting();
        GlStateManager.bindTexture(boundTexture);
        if (texture) GlStateManager.enableTexture();
        else GlStateManager.disableTexture();
        GlStateManager.activeTexture(GLX.GL_TEXTURE0 + unit);
        GLX.multiTexCoord2f(GLX.GL_TEXTURE1, this.lightU, this.lightV);
        GlStateManager.color4f(red, green, blue, opacity);
    }

    private boolean beginInstancing() {
        RenderDevice.enterManagedCode();
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            return this.instancing.begin(commandList);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    private void drawInstances(Pass pass) {
        RenderDevice.enterManagedCode();
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            this.instancing.draw(commandList, pass.refs, pass.refCount, pass.alphaTest ? pass.alphaRef : -1.0F);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    public void close(CommandList commandList) {
        this.discard();
        this.instancing.close(commandList);
    }

    private boolean tracks() {
        return this.matrixMode == GL11.GL_MODELVIEW && !this.lost;
    }

    private boolean canCapture(boolean textured) {
        return this.tracks() && GlStateManager.texture == 0 && !GlStateManager.LIGHTING.enabled
                && GlStateManager.TEXTURES[0].state.enabled == textured;
    }

    private int packedLight() {
        int u = (int)this.lightU & 0xFFFF;
        int v = (int)this.lightV & 0xFFFF;
        return LITTLE_ENDIAN ? u | v << 16 : v | u << 16;
    }

    private void quads(Pass pass, BufferBuilder buffer, boolean textured) {
        int count = buffer.getVertexCount() / 4 * 4;
        IntBuffer source = ((BufferBuilderAccessor) buffer).argentum$getIntBuffer();
        int stride = buffer.getFormat().getIntSize();
        int color = textured ? 5 : 3;
        int light = this.packedLight();
        int[] out = this.vertices(count);
        for (int vertex = 0; vertex < count; vertex++) {
            int from = vertex * stride;
            int to = vertex * STRIDE;
            this.matrices.transformPosition(this.position.set(Float.intBitsToFloat(source.get(from)),
                    Float.intBitsToFloat(source.get(from + 1)), Float.intBitsToFloat(source.get(from + 2))));
            out[to] = Float.floatToRawIntBits(this.position.x);
            out[to + 1] = Float.floatToRawIntBits(this.position.y);
            out[to + 2] = Float.floatToRawIntBits(this.position.z);
            out[to + 3] = textured ? source.get(from + 3) : 0;
            out[to + 4] = textured ? source.get(from + 4) : 0;
            out[to + 5] = source.get(from + color);
            out[to + 6] = light;
        }
        pass.buffer.argentum$appendVertices(out, count * STRIDE);
    }

    private int[] vertices(int count) {
        if (this.vertices.length < count * STRIDE) this.vertices = new int[count * STRIDE];
        return this.vertices;
    }

    private int texture(Identifier location) {
        if (location != this.lastLocation) {
            TextureManager textureManager = Minecraft.getInstance().getTextureManager();
            Texture texture = textureManager.get(location);
            if (texture == null) {
                textureManager.bind(location);
                texture = textureManager.get(location);
            }
            this.lastLocation = location;
            this.lastTexture = texture.getGlId();
        }
        return this.lastTexture;
    }

    private Pass pass(int texture) {
        for (int i = 0; i < this.passCount; i++) {
            Pass pass = this.passes.get(i);
            if (pass.matches(texture)) return pass;
        }
        if (this.passCount == this.passes.size()) this.passes.add(new Pass());
        Pass pass = this.passes.get(this.passCount++);
        pass.capture(texture);
        pass.buffer.begin(GL11.GL_QUADS, FORMAT);
        return pass;
    }

    public static final class CachedQuads {
        int generation;
        int base;
        boolean rejected;
    }

    private static final class Pass {
        private final BufferBuilder buffer = new BufferBuilder(16 * 1024);
        private int[] refs = new int[1024];
        private int refCount;
        private int texture;
        private boolean depthTest;
        private boolean depthMask;
        private int depthFunc;
        private boolean blend;
        private int sourceRgb;
        private int destinationRgb;
        private int sourceAlpha;
        private int destinationAlpha;
        private boolean alphaTest;
        private int alphaFunc;
        private float alphaRef;
        private boolean cull;

        private void capture(int texture) {
            this.texture = texture;
            this.depthTest = GlStateManager.DEPTH.state.enabled;
            this.depthMask = GlStateManager.DEPTH.mask;
            this.depthFunc = GlStateManager.DEPTH.func;
            this.blend = GlStateManager.BLEND.state.enabled;
            this.sourceRgb = GlStateManager.BLEND.sfactorRGB;
            this.destinationRgb = GlStateManager.BLEND.dfactorRGB;
            this.sourceAlpha = GlStateManager.BLEND.sfactorAlpha;
            this.destinationAlpha = GlStateManager.BLEND.dfactorAlpha;
            this.alphaTest = GlStateManager.ALPHA_TEST.state.enabled;
            this.alphaFunc = GlStateManager.ALPHA_TEST.func;
            this.alphaRef = GlStateManager.ALPHA_TEST.ref;
            this.cull = GlStateManager.CULL.state.enabled;
        }

        private boolean matches(int texture) {
            return this.texture == texture
                    && this.depthTest == GlStateManager.DEPTH.state.enabled
                    && this.depthMask == GlStateManager.DEPTH.mask
                    && this.depthFunc == GlStateManager.DEPTH.func
                    && this.blend == GlStateManager.BLEND.state.enabled
                    && this.sourceRgb == GlStateManager.BLEND.sfactorRGB
                    && this.destinationRgb == GlStateManager.BLEND.dfactorRGB
                    && this.sourceAlpha == GlStateManager.BLEND.sfactorAlpha
                    && this.destinationAlpha == GlStateManager.BLEND.dfactorAlpha
                    && this.alphaTest == GlStateManager.ALPHA_TEST.state.enabled
                    && this.alphaFunc == GlStateManager.ALPHA_TEST.func
                    && this.alphaRef == GlStateManager.ALPHA_TEST.ref
                    && this.cull == GlStateManager.CULL.state.enabled;
        }

        private boolean instanceable() {
            return !this.alphaTest || this.alphaFunc == GL11.GL_GREATER;
        }

        private void refs(int base, int quads, int tag, int alpha) {
            if (this.refs.length < (this.refCount + quads) * 2) {
                this.refs = Arrays.copyOf(this.refs, Math.max(this.refs.length * 2, (this.refCount + quads) * 2));
            }
            int tagBits = Float.floatToRawIntBits(tag + alpha / 256.0F);
            for (int quad = 0; quad < quads; quad++) {
                int offset = (this.refCount + quad) * 2;
                this.refs[offset] = Float.floatToRawIntBits(base + quad);
                this.refs[offset + 1] = tagBits;
            }
            this.refCount += quads;
        }

        private int order() {
            return (this.texture != 0 ? 4 : 0) | (this.depthTest ? 2 : 0) | (this.depthMask ? 1 : 0);
        }

        private void apply() {
            setDepth(this.depthTest, this.depthMask, this.depthFunc);
            setBlend(this.blend, this.sourceRgb, this.destinationRgb, this.sourceAlpha, this.destinationAlpha);
            setAlpha(this.alphaTest, this.alphaFunc, this.alphaRef);
            setCull(this.cull);
            if (this.texture != 0) {
                GlStateManager.enableTexture();
                GlStateManager.bindTexture(this.texture);
            } else {
                GlStateManager.disableTexture();
            }
        }

        private static void setDepth(boolean test, boolean mask, int func) {
            if (test) GlStateManager.enableDepthTest();
            else GlStateManager.disableDepthTest();
            GlStateManager.depthMask(mask);
            GlStateManager.depthFunc(func);
        }

        private static void setBlend(boolean enabled, int sourceRgb, int destinationRgb, int sourceAlpha, int destinationAlpha) {
            if (enabled) GlStateManager.enableBlend();
            else GlStateManager.disableBlend();
            GlStateManager.blendFuncSeparate(sourceRgb, destinationRgb, sourceAlpha, destinationAlpha);
        }

        private static void setAlpha(boolean enabled, int func, float ref) {
            if (enabled) GlStateManager.enableAlphaTest();
            else GlStateManager.disableAlphaTest();
            GlStateManager.alphaFunc(func, ref);
        }

        private static void setCull(boolean enabled) {
            if (enabled) GlStateManager.enableCull();
            else GlStateManager.disableCull();
        }
    }
}
