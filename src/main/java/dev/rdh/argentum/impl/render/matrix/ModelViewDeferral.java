package dev.rdh.argentum.impl.render.matrix;

import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import org.lwjgl.opengl.GL11;

public final class ModelViewDeferral {
    private DeferredModelView current;
    private int matrixMode = GL11.GL_MODELVIEW;

    public static ModelViewDeferral active() {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        ModelViewDeferral deferral = renderer == null ? null : renderer.getModelViewDeferral();
        return deferral != null && deferral.current != null ? deferral : null;
    }

    public static DeferredModelView current() {
        ModelViewDeferral deferral = active();
        return deferral == null ? null : deferral.current;
    }

    public static void loadCurrent() {
        DeferredModelView view = current();
        if (view != null) view.load();
    }

    public int matrixMode() {
        return this.matrixMode;
    }

    public void setMatrixMode(int mode) {
        this.matrixMode = mode;
    }

    void enter(DeferredModelView view) {
        if (this.current == null) {
            this.matrixMode = GL11.GL_MODELVIEW;
        } else {
            this.current.load();
        }
        view.outer = this.current;
        this.current = view;
    }

    void exit(DeferredModelView view) {
        if (this.current == view) {
            this.current = view.outer;
        } else {
            for (DeferredModelView inner = this.current; inner != null; inner = inner.outer) {
                if (inner.outer == view) {
                    inner.outer = view.outer;
                    break;
                }
            }
        }
        view.outer = null;
    }
}
