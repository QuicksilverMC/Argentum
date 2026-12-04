package dev.rdh.argentum.api.render.gui.hud;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.gui.hud.HudRecorder;

import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.BufferUploader;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import org.lwjgl.opengl.GL11;

import java.util.function.Supplier;

/** Batches for drawing HUD elements in a few draw calls. Render thread only. */
public final class HudBatch {
    private static final BufferUploader UPLOADER = new BufferUploader();

    private HudBatch() {}

    /** {@return a batch of solid rectangles} */
    public static Colored colored() {
        return new Colored();
    }

    /** {@return a batch of quads from the bound texture, with room for {@code capacityBytes} of vertices to start} */
    public static Textured textured(int capacityBytes) {
        return new Textured(capacityBytes);
    }

    /** {@return a text batch for {@code renderer}} */
    public static Text text(TextRenderer renderer) {
        return new Text(() -> renderer, null);
    }

    /**
     * {@return a text batch for {@code renderer}}
     *
     * @param beforeText draws what belongs under the text, such as a {@link Colored} background; runs before any of
     *                   the batch's text is drawn
     */
    public static Text text(TextRenderer renderer, Runnable beforeText) {
        return new Text(() -> renderer, beforeText);
    }

    /** Like {@link #text(TextRenderer, Runnable)}, getting the renderer each time the batch begins. */
    public static Text text(Supplier<TextRenderer> renderer, Runnable beforeText) {
        return new Text(renderer, beforeText);
    }

    /** Collects text drawn between {@link #begin()} and {@link #draw()}, then draws it at once. */
    public static final class Text {
        private final Supplier<TextRenderer> renderer;
        private final Runnable beforeText;
        private TextRenderer active;
        private boolean drawing;

        private Text(Supplier<TextRenderer> renderer, Runnable beforeText) {
            this.renderer = renderer;
            this.beforeText = beforeText;
        }

        public void begin() {
            if (this.drawing) {
                warnUnbalanced();
                this.draw();
            }
            this.active = this.renderer.get();
            this.active.argentum$beginBatch(this.beforeText);
            this.drawing = true;
        }

        public boolean isDrawing() {
            return this.drawing;
        }

        public void draw() {
            this.draw(this.beforeText);
        }

        /** Draws the collected text, running {@code beforeText} first instead of the batch's own. */
        public void draw(Runnable beforeText) {
            if (!this.drawing) return;
            try {
                if (beforeText != null) beforeText.run();
            } finally {
                this.drawing = false;
                this.active.argentum$endBatch();
            }
        }
    }

    private static boolean warned;

    private static void warnUnbalanced() {
        if (warned) return;
        warned = true;
        Argentum.LOGGER.warn("A HUD text batch was still active when it was begun again, so it was flushed late. "
                + "Something rendered this HUD element twice, cancelled its render, or threw part way through.",
                new Throwable());
    }

    /** Solid rectangles, drawn on {@link #draw()}. Running it draws it. */
    public static final class Colored implements Runnable {
        private final HudRecorder recorder = new HudRecorder();
        private boolean drawing;

        private Colored() {
        }

        public void fill(int left, int top, int right, int bottom, int color) {
            if ((color >>> 24) == 0) return;
            this.drawing = true;
            this.recorder.fill(HudRecorder.LAYER_BACKGROUND, left, top, right, bottom, color);
        }

        public void draw() {
            if (!this.drawing) {
                return;
            }

            this.recorder.flush();
            this.drawing = false;
        }

        @Override
        public void run() {
            this.draw();
        }
    }

    /** Textured quads, drawn on {@link #draw()} with the bound texture. */
    public static final class Textured {
        private final BufferBuilder buffer;
        private boolean drawing;

        private Textured(int capacityBytes) {
            this.buffer = new BufferBuilder(capacityBytes / Integer.BYTES);
        }

        public boolean isEmpty() {
            return !this.drawing;
        }

        /**
         * Adds a {@code width} by {@code height} quad at {@code x, y}, sampling a {@code sourceWidth} by
         * {@code sourceHeight} region at {@code u, v} of a {@code textureWidth} by {@code textureHeight} texture.
         */
        public void quad(float x, float y, float u, float v, int sourceWidth, int sourceHeight, int width, int height, float textureWidth, float textureHeight, float z) {
            if (!this.drawing) {
                this.buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
                this.drawing = true;
            }

            float u0 = u / textureWidth;
            float v0 = v / textureHeight;
            float u1 = (u + sourceWidth) / textureWidth;
            float v1 = (v + sourceHeight) / textureHeight;
            this.buffer.vertex(x, y + height, z).texture(u0, v1).nextVertex();
            this.buffer.vertex(x + width, y + height, z).texture(u1, v1).nextVertex();
            this.buffer.vertex(x + width, y, z).texture(u1, v0).nextVertex();
            this.buffer.vertex(x, y, z).texture(u0, v0).nextVertex();
        }

        public void draw() {
            if (!this.drawing) {
                return;
            }

            this.buffer.end();
            UPLOADER.end(this.buffer);
            this.drawing = false;
        }
    }
}
