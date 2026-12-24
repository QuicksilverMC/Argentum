package dev.rdh.argentum.impl.render.gui.hud.item;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.BufferUploader;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.VertexFormat;
import net.minecraft.client.render.vertex.VertexFormatElement;
import net.minecraft.resource.Identifier;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.util.Arrays;

final class GuiItemGlints {
    private static final Identifier TEXTURE = new Identifier("textures/misc/enchanted_item_glint.png");

    private static final VertexFormat FORMAT = new VertexFormat();

    static {
        FORMAT.addElement(DefaultVertexFormat.POSITION_ELEMENT);
        FORMAT.addElement(DefaultVertexFormat.UV0_ELEMENT);
        FORMAT.addElement(new VertexFormatElement(1, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.UV, 2));
    }

    private final BufferBuilder buffer = new BufferBuilder(64 * 1024 / Integer.BYTES);
    private final BufferUploader uploader = new BufferUploader();

    private float[] data = new float[1024 * 9];
    private int size;

    void quad(int slot, int x, int y, float z, TextureAtlasSprite sprite) {
        int offset = this.size++ * 9;
        if (offset == this.data.length) this.data = Arrays.copyOf(this.data, this.data.length * 2);

        this.data[offset] = x;
        this.data[offset + 1] = y;
        this.data[offset + 2] = z;
        this.data[offset + 3] = GuiItemAtlas.u0(slot);
        this.data[offset + 4] = GuiItemAtlas.v0(slot);
        this.data[offset + 5] = sprite.getUMin();
        this.data[offset + 6] = sprite.getVMin();
        this.data[offset + 7] = sprite.getUMax();
        this.data[offset + 8] = sprite.getVMax();
    }

    boolean isEmpty() {
        return this.size == 0;
    }

    void flush(int atlasTexture) {
        if (this.size == 0) return;

        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_COLOR, GL11.GL_ONE, GL11.GL_SRC_COLOR, GL11.GL_ONE);
        GlStateManager.depthMask(false);
        GlStateManager.depthFunc(GL11.GL_EQUAL);
        GlStateManager.color4f(0.5F, 0.25F, 0.8F, 1.0F);

        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        GlStateManager.enableTexture();
        GlStateManager.bindTexture(atlasTexture);
        this.maskTexture();

        GlStateManager.activeTexture(GLX.GL_TEXTURE1);
        GlStateManager.enableTexture();
        int lightmap = GlStateManager.TEXTURES[1].texture;
        // Cera's shader passes reset the cached bindings to -1
        if (lightmap == -1) lightmap = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        Minecraft.getInstance().getTextureManager().bind(TEXTURE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);

        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        try {
            this.drawPass(3000, 1.0F, -50.0F);
            this.drawPass(4873, -1.0F, 10.0F);
        } finally {
            GlStateManager.popMatrix();
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
            // Vanilla draws GUI entities and name tags with this unit enabled without binding the lightmap again
            GlStateManager.bindTexture(lightmap);
            GlStateManager.disableTexture();
            GlStateManager.activeTexture(GLX.GL_TEXTURE0);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_RGB, GL11.GL_SRC_COLOR);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_RGB, GL13.GL_PREVIOUS);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_MODULATE);
            GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.depthMask(true);
            this.size = 0;
        }
    }

    private void drawPass(int period, float direction, float rotation) {
        GlStateManager.loadIdentity();
        GlStateManager.scalef(8.0F, 8.0F, 8.0F);
        float offset = (float) (Minecraft.getTime() % period) / period / 8.0F;
        GlStateManager.translatef(direction * offset, 0.0F, 0.0F);
        GlStateManager.rotatef(rotation, 0.0F, 0.0F, 1.0F);

        this.buffer.begin(GL11.GL_QUADS, FORMAT);
        for (int i = 0; i < this.size; i++) {
            int offsetIndex = i * 9;
            float x = this.data[offsetIndex];
            float y = this.data[offsetIndex + 1];
            float z = this.data[offsetIndex + 2];
            float u = this.data[offsetIndex + 3];
            float v = this.data[offsetIndex + 4];
            float extent = GuiItemAtlas.UV_EXTENT;
            float padU = (this.data[offsetIndex + 7] - this.data[offsetIndex + 5]) * GuiItemIcons.PADDING / 16.0F;
            float padV = (this.data[offsetIndex + 8] - this.data[offsetIndex + 6]) * GuiItemIcons.PADDING / 16.0F;
            float glintU0 = this.data[offsetIndex + 5] - padU;
            float glintV0 = this.data[offsetIndex + 6] - padV;
            float glintU1 = this.data[offsetIndex + 7] + padU;
            float glintV1 = this.data[offsetIndex + 8] + padV;
            float x0 = x - GuiItemIcons.PADDING;
            float y0 = y - GuiItemIcons.PADDING;
            float x1 = x + 16 + GuiItemIcons.PADDING;
            float y1 = y + 16 + GuiItemIcons.PADDING;
            this.vertex(x0, y1, z, u, v, glintU0, glintV1);
            this.vertex(x1, y1, z, u + extent, v, glintU1, glintV1);
            this.vertex(x1, y0, z, u + extent, v + extent, glintU1, glintV0);
            this.vertex(x0, y0, z, u, v + extent, glintU0, glintV0);
        }
        this.buffer.end();
        this.uploader.end(this.buffer);
    }

    private void vertex(float x, float y, float z, float maskU, float maskV, float glintU, float glintV) {
        this.buffer.vertex(x, y, z).texture(maskU, maskV).texture(glintU, glintV).nextVertex();
    }

    private void maskTexture() {
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL13.GL_COMBINE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_RGB, GL11.GL_MODULATE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_RGB, GL11.GL_TEXTURE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND0_RGB, GL11.GL_SRC_ALPHA);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE1_RGB, GL13.GL_PRIMARY_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_OPERAND1_RGB, GL11.GL_SRC_COLOR);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_COMBINE_ALPHA, GL11.GL_REPLACE);
        GL11.glTexEnvi(GL11.GL_TEXTURE_ENV, GL13.GL_SOURCE0_ALPHA, GL11.GL_TEXTURE);
    }

}
