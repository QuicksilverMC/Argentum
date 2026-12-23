package dev.rdh.argentum.impl.render.matrix;

import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

public final class DeferredModelView {
    private static final int STACK_SIZE = 64;

    private final ModelViewDeferral owner;
    private final Runnable beforeLoad;
    private final Matrix4fStack matrices = new Matrix4fStack(STACK_SIZE);
    private final Matrix4f multiplied = new Matrix4f();
    DeferredModelView outer;
    private boolean active;
    private boolean loaded;
    private boolean lost;
    private boolean underflowed;
    private int depth;
    private int loadDepth;

    public DeferredModelView(ModelViewDeferral owner, Runnable beforeLoad) {
        this.owner = owner;
        this.beforeLoad = beforeLoad;
    }

    public void begin() {
        this.end();
        this.matrices.clear();
        this.depth = 0;
        this.loaded = false;
        this.lost = false;
        this.underflowed = false;
        this.owner.enter(this);
        this.active = true;
    }

    public void end() {
        if (!this.active) return;
        this.active = false;
        this.owner.exit(this);
        boolean pop = this.loaded && !this.underflowed;
        boolean moved = !this.lost && this.depth == 0 && (this.matrices.properties() & Matrix4f.PROPERTY_IDENTITY) == 0;
        if (!pop && !moved) return;
        this.inModelView(() -> {
            if (pop) GL11.glPopMatrix();
            if (moved) this.multiplyMirror();
        });
    }

    public void cancel() {
        if (!this.active) return;
        this.active = false;
        this.owner.exit(this);
    }

    public Matrix4fStack matrices() {
        return this.matrices;
    }

    public boolean mirrors() {
        return this.active && !this.lost;
    }

    public boolean tracks() {
        return this.mirrors() && this.owner.matrixMode() == GL11.GL_MODELVIEW;
    }

    public boolean defers() {
        return this.active && !this.loaded;
    }

    public void load() {
        if (!this.active || this.loaded) return;
        if (this.beforeLoad != null) this.beforeLoad.run();
        this.inModelView(this::pushLoaded);
        this.loaded = true;
        this.loadDepth = this.depth;
    }

    public boolean pushMatrix() {
        if (!this.tracks()) return false;
        if (this.depth == STACK_SIZE - 1) return this.lose();
        this.matrices.pushMatrix();
        this.depth++;
        return !this.loaded;
    }

    public boolean popMatrix() {
        if (!this.tracks()) return false;
        if (this.depth == 0) {
            this.underflowed = true;
            return this.lose();
        }
        this.matrices.popMatrix();
        this.depth--;
        if (!this.loaded || this.depth >= this.loadDepth) return !this.loaded;
        this.loadDepth = this.depth;
        GL11.glPopMatrix();
        this.pushLoaded();
        return true;
    }

    public boolean loadIdentity() {
        return this.tracks() && this.lose();
    }

    public boolean translate(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.translate(x, y, z);
        return !this.loaded;
    }

    public boolean rotate(float angle, float x, float y, float z) {
        if (!this.tracks()) return false;
        float length = (float)Math.sqrt(x * x + y * y + z * z);
        if (length != 0.0F) this.matrices.rotate((float)Math.toRadians(angle), x / length, y / length, z / length);
        return !this.loaded;
    }

    public boolean scale(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.scale(x, y, z);
        return !this.loaded;
    }

    public boolean multiply(FloatBuffer matrix) {
        if (!this.tracks()) return false;
        this.matrices.mul(this.multiplied.set(matrix));
        return !this.loaded;
    }

    private boolean lose() {
        this.load();
        this.lost = true;
        return false;
    }

    private void pushLoaded() {
        GL11.glPushMatrix();
        this.multiplyMirror();
    }

    private void multiplyMirror() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL11.glMultMatrixf(this.matrices.get(stack.mallocFloat(16)));
        }
    }

    private void inModelView(Runnable action) {
        int mode = this.owner.matrixMode();
        if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(GL11.GL_MODELVIEW);
        action.run();
        if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(mode);
    }
}
