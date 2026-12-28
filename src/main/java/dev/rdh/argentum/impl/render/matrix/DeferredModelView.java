package dev.rdh.argentum.impl.render.matrix;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.nio.FloatBuffer;

public final class DeferredModelView {
    private static final int STACK_SIZE = 64;
    private static final int PUSH = 0;
    private static final int TRANSLATE = 1;
    private static final int ROTATE = 2;
    private static final int SCALE = 3;
    private static final int MULTIPLY = 4;

    private final ModelViewDeferral owner;
    private final Runnable beforeLoad;
    private final Matrix4fStack matrices = new Matrix4fStack(STACK_SIZE);
    private final Matrix4f multiplied = new Matrix4f();
    // GL gets the original calls, not the mirror's product: the two round differently, and layers drawn with
    // GL_EQUAL need every pass over a model to land on the same depth
    private final FloatArrayList pending = new FloatArrayList();
    private final int[] pendingBeforePush = new int[STACK_SIZE];
    DeferredModelView outer;
    private boolean active;
    private boolean loaded;
    private boolean lost;
    private int depth;

    public DeferredModelView(ModelViewDeferral owner, Runnable beforeLoad) {
        this.owner = owner;
        this.beforeLoad = beforeLoad;
    }

    public void begin() {
        this.end();
        this.matrices.clear();
        this.pending.clear();
        this.depth = 0;
        this.loaded = false;
        this.lost = false;
        this.owner.enter(this);
        this.active = true;
    }

    public void end() {
        if (!this.active) return;
        this.active = false;
        this.owner.exit(this);
        if (this.loaded) {
            // a renderer that threw left its matrices pushed
            if (this.depth > 0) this.inModelView(this::popOpen);
        } else if (this.depth == 0 && !this.pending.isEmpty()) {
            this.inModelView(this::replay);
        }
    }

    private void popOpen() {
        for (; this.depth > 0; this.depth--) GL11.glPopMatrix();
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
        return this.mirrors() && this.changesModelView();
    }

    private boolean changesModelView() {
        return this.active && this.owner.matrixMode() == GL11.GL_MODELVIEW;
    }

    public boolean defers() {
        return this.active && !this.loaded;
    }

    public void load() {
        if (!this.active || this.loaded) return;
        if (this.beforeLoad != null) this.beforeLoad.run();
        this.inModelView(this::replay);
        this.loaded = true;
    }

    public boolean pushMatrix() {
        if (!this.changesModelView()) return false;
        if (!this.lost && this.depth == STACK_SIZE - 1) this.lose();
        if (!this.lost) this.matrices.pushMatrix();
        if (!this.loaded) {
            this.pendingBeforePush[this.depth] = this.pending.size();
            this.pending.add(PUSH);
        }
        this.depth++;
        return !this.loaded;
    }

    public boolean popMatrix() {
        if (!this.changesModelView()) return false;
        if (!this.lost && this.depth == 0) this.lose();
        if (!this.lost) this.matrices.popMatrix();
        this.depth--;
        if (!this.loaded) this.pending.size(this.pendingBeforePush[this.depth]);
        return !this.loaded;
    }

    public boolean loadIdentity() {
        return this.tracks() && this.lose();
    }

    public boolean translate(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.translate(x, y, z);
        this.defer(TRANSLATE, x, y, z);
        return !this.loaded;
    }

    public boolean rotate(float angle, float x, float y, float z) {
        if (!this.tracks()) return false;
        float length = (float)Math.sqrt(x * x + y * y + z * z);
        if (length != 0.0F) this.matrices.rotate((float)Math.toRadians(angle), x / length, y / length, z / length);
        if (!this.loaded) {
            this.defer(ROTATE, x, y, z);
            this.pending.add(angle);
        }
        return !this.loaded;
    }

    public boolean scale(float x, float y, float z) {
        if (!this.tracks()) return false;
        this.matrices.scale(x, y, z);
        this.defer(SCALE, x, y, z);
        return !this.loaded;
    }

    public boolean multiply(FloatBuffer matrix) {
        if (!this.tracks()) return false;
        this.matrices.mul(this.multiplied.set(matrix));
        if (!this.loaded) {
            this.pending.add(MULTIPLY);
            for (int i = 0; i < 16; i++) this.pending.add(matrix.get(matrix.position() + i));
        }
        return !this.loaded;
    }

    private boolean lose() {
        this.load();
        this.lost = true;
        return false;
    }

    private void defer(int call, float x, float y, float z) {
        if (this.loaded) return;
        this.pending.add(call);
        this.pending.add(x);
        this.pending.add(y);
        this.pending.add(z);
    }

    private void replay() {
        float[] calls = this.pending.elements();
        for (int i = 0; i < this.pending.size(); ) {
            switch ((int)calls[i++]) {
                case PUSH -> GL11.glPushMatrix();
                case TRANSLATE -> GL11.glTranslatef(calls[i++], calls[i++], calls[i++]);
                case ROTATE -> {
                    GL11.glRotatef(calls[i + 3], calls[i], calls[i + 1], calls[i + 2]);
                    i += 4;
                }
                case SCALE -> GL11.glScalef(calls[i++], calls[i++], calls[i++]);
                case MULTIPLY -> {
                    try (MemoryStack stack = MemoryStack.stackPush()) {
                        GL11.glMultMatrixf(stack.mallocFloat(16).put(0, calls, i, 16));
                    }
                    i += 16;
                }
            }
        }
        this.pending.clear();
    }

    private void inModelView(Runnable action) {
        int mode = this.owner.matrixMode();
        if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(GL11.GL_MODELVIEW);
        action.run();
        if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(mode);
    }
}
