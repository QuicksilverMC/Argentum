package dev.rdh.argentum.impl.render.gui.font;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.AbstractTexture;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.resource.manager.ResourceManager;
import net.minecraft.resource.Identifier;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;

final class GlyphAtlas {
    static final int SIZE = 512;
    static final float WHITE = 0.5F / SIZE;

    private final String name;
    private final List<Page> pages = new ObjectArrayList<>(1);
    private int x;
    private int y;
    private int rowHeight;

    GlyphAtlas(String name) {
        this.name = name;
    }

    void bake(Glyph glyph) {
        Glyph.Sheet sheet = glyph.sheet;
        if (!sheet.load()) return;
        int scale = sheet.scale;
        int width = glyph.srcWidth * scale;
        int height = glyph.srcHeight * scale;
        if (width >= SIZE || height >= SIZE) return;

        int[] texels = new int[width * height];
        for (int row = 0; row < height; row++) {
            System.arraycopy(sheet.pixels, (glyph.srcY * scale + row) * sheet.width + glyph.srcX * scale, texels, row * width, width);
        }
        Page page = this.place(texels, width, height);

        glyph.page = page.id;
        glyph.u0 = this.x / (float) SIZE;
        glyph.v0 = this.y / (float) SIZE;
        glyph.u1 = (this.x + (glyph.width - 0.01F) * glyph.oversample * scale) / SIZE;
        glyph.v1 = (this.y + (glyph.height - 0.01F) * glyph.oversample * scale) / SIZE;

        this.advance(width, height);
    }

    // the glyph over its shadow, one unit down and right, at gray `shade`: tinted by the text color that gives
    // the shadow color too, so a shadowed glyph is one quad
    Glyph.Shadowed bakeShadowed(Glyph glyph, int shade) {
        Glyph.Sheet sheet = glyph.sheet;
        if (!sheet.load()) return Glyph.Shadowed.NONE;
        int scale = sheet.scale;
        float unit = glyph.oversample * scale;
        int offset = Math.round(unit);
        int srcWidth = glyph.srcWidth * scale;
        int srcHeight = glyph.srcHeight * scale;
        int width = srcWidth + offset;
        int height = srcHeight + offset;
        if (offset != unit || width >= SIZE || height >= SIZE) return Glyph.Shadowed.NONE;

        int shadow = 0xFF000000 | shade << 16 | shade << 8 | shade;
        int[] texels = new int[width * height];
        for (int row = 0; row < srcHeight; row++) {
            for (int column = 0; column < srcWidth; column++) {
                int texel = sheet.pixels[(glyph.srcY * scale + row) * sheet.width + glyph.srcX * scale + column];
                int alpha = texel >>> 24;
                if (alpha == 0) continue;
                if (alpha != 0xFF || (texel & 0xFFFFFF) != 0xFFFFFF) return Glyph.Shadowed.NONE;
                int under = (row + offset) * width + column + offset;
                if (texels[under] == 0) texels[under] = shadow;
            }
        }
        for (int row = 0; row < srcHeight; row++) {
            for (int column = 0; column < srcWidth; column++) {
                int texel = sheet.pixels[(glyph.srcY * scale + row) * sheet.width + glyph.srcX * scale + column];
                if (texel >>> 24 != 0) texels[row * width + column] = texel;
            }
        }
        Page page = this.place(texels, width, height);
        Glyph.Shadowed shadowed = new Glyph.Shadowed(page.id, this.x / (float) SIZE, this.y / (float) SIZE,
                (this.x + (glyph.width + 1.0F - 0.01F) * unit) / SIZE, (this.y + (glyph.height + 1.0F - 0.01F) * unit) / SIZE);
        this.advance(width, height);
        return shadowed;
    }

    private Page place(int[] texels, int width, int height) {
        if (this.pages.isEmpty()) this.addPage();
        if (this.x + width > SIZE) this.newRow();
        if (this.y + height > SIZE) {
            this.addPage();
            if (this.x + width > SIZE) this.newRow();
        }
        Page page = this.pages.get(this.pages.size() - 1);
        page.upload(texels, width, height, this.x, this.y);
        return page;
    }

    private void advance(int width, int height) {
        this.x += width;
        this.rowHeight = Math.max(this.rowHeight, height);
    }

    Identifier whitePage(Identifier current) {
        for (Page page : this.pages) {
            if (page.id == current) return current;
        }
        if (this.pages.isEmpty()) this.addPage();
        return this.pages.get(0).id;
    }

    void reset() {
        for (Page page : this.pages) page.clearGlId();
        this.pages.clear();
    }

    private void newRow() {
        this.x = 0;
        this.y += this.rowHeight;
        this.rowHeight = 0;
    }

    private void addPage() {
        Page page = new Page(new Identifier("argentum", "font/" + this.name + "/" + this.pages.size()));
        Minecraft.getInstance().getTextureManager().register(page.id, page);
        this.pages.add(page);
        page.upload(new int[] {-1}, 1, 1, 0, 0);
        this.x = 1;
        this.y = 0;
        this.rowHeight = 1;
    }

    private static final class Page extends AbstractTexture {
        private final Identifier id;

        private Page(Identifier id) {
            this.id = id;
        }

        @Override
        public void load(ResourceManager resourceManager) {
        }

        private void upload(int[] texels, int width, int height, int x, int y) {
            int previous = GlStateManager.TEXTURES[0].texture;
            if (this.glId == -1) {
                TextureUtil.prepare(this.getGlId(), SIZE, SIZE);
            } else {
                GlStateManager.bindTexture(this.glId);
            }
            TextureUtil.upload(new int[][] {texels}, width, height, x, y, false, false);
            GlStateManager.bindTexture(previous);
        }
    }
}
