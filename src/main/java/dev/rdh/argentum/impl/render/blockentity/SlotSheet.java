package dev.rdh.argentum.impl.render.blockentity;

import org.lwjgl.opengl.GL11;

import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.resource.Identifier;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public final class SlotSheet {
    private static final long IDLE_BEFORE_REUSE = TimeUnit.SECONDS.toNanos(2);

    private final int[] pages;
    private int pageCount;
    private final boolean ownsPages;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int columns;
    private final int slotsPerPage;
    private final int slotWidth;
    private final int slotHeight;
    private final int textureHeight;
    private final int mipLevels;
    private final float atlasWidth;
    private final float atlasHeight;
    private final PixelSource source;
    private final Entry[] slots;
    private final Map<Identifier, Entry> entries = new ConcurrentHashMap<>();
    private final Set<Identifier> rejected = new HashSet<>();

    private SlotSheet(int[] pages, boolean ownsPages, int x, int y, int width, int height, float atlasWidth, float atlasHeight,
            int mipLevels, int slotWidth, int slotHeight, int textureHeight, PixelSource source) {
        this.pages = pages;
        this.pageCount = ownsPages ? 0 : pages.length;
        this.ownsPages = ownsPages;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.columns = width / slotWidth;
        this.slotsPerPage = this.columns * (height / slotHeight);
        this.slotWidth = slotWidth;
        this.slotHeight = slotHeight;
        this.textureHeight = textureHeight;
        this.mipLevels = mipLevels;
        this.atlasWidth = atlasWidth;
        this.atlasHeight = atlasHeight;
        this.source = source;
        this.slots = new Entry[this.slotsPerPage * pages.length];
    }

    static SlotSheet of(TextureAtlas atlas, String name, int mipLevels, int slotWidth, int slotHeight, int textureHeight,
            PixelSource source) {
        if (!(atlas.getSprite(name) instanceof EntityTextureSprite sheet)) return null;
        return new SlotSheet(new int[]{atlas.getGlId()}, false, sheet.getX(), sheet.getY(), sheet.getWidth(), sheet.getHeight(),
                BakedBlockEntities.Region.atlasSize(sheet.getWidth(), sheet.getUMin(), sheet.getUMax()),
                BakedBlockEntities.Region.atlasSize(sheet.getHeight(), sheet.getVMin(), sheet.getVMax()),
                mipLevels, slotWidth, slotHeight, textureHeight, source);
    }

    static SlotSheet paged(int pageWidth, int pageHeight, int maxPages, int mipLevels, int slotWidth, int slotHeight, int textureHeight,
            PixelSource source) {
        return new SlotSheet(new int[maxPages], true, 0, 0, pageWidth, pageHeight, pageWidth, pageHeight,
                mipLevels, slotWidth, slotHeight, textureHeight, source);
    }

    public int pageTexture(int page) {
        return page < this.pageCount ? this.pages[page] : 0;
    }

    public Entry entry(Identifier key) {
        Entry entry = this.entries.get(key);
        if (entry != null) entry.lastUsed = System.nanoTime();
        return entry;
    }

    public Entry upload(Identifier key) {
        Entry entry = this.entry(key);
        if (entry != null || this.rejected.contains(key)) return entry;
        int slot = this.freeSlot();
        if (slot < 0) return null;
        int[] pixels;
        try {
            pixels = this.source.pixels(key);
        } catch (IOException exception) {
            this.rejected.add(key);
            return null;
        }
        if (pixels == null) return null;

        Entry previous = this.slots[slot];
        if (previous != null) {
            previous.evicted = true;
            this.entries.remove(previous.key);
        }

        int page = slot / this.slotsPerPage;
        int local = slot % this.slotsPerPage;
        int slotX = this.x + local % this.columns * this.slotWidth;
        int slotY = this.y + local / this.columns * this.slotHeight;
        this.write(page, slotX, slotY, pixels);

        entry = new Entry(key, new BakedBlockEntities.Region(slotX / this.atlasWidth, slotY / this.atlasHeight,
                this.slotWidth / this.atlasWidth, this.textureHeight / this.atlasHeight, pixels, this.slotWidth, this.textureHeight),
                page, slotX, slotY);
        this.slots[slot] = entry;
        this.entries.put(key, entry);
        return entry;
    }

    public void refresh(Identifier key) {
        Entry entry = this.entries.get(key);
        if (entry == null) return;
        int[] pixels;
        try {
            pixels = this.source.pixels(key);
        } catch (IOException exception) {
            return;
        }
        if (pixels != null) this.write(entry.page, entry.slotX, entry.slotY, pixels);
    }

    private void write(int page, int slotX, int slotY, int[] pixels) {
        int[][] levels = new int[this.mipLevels + 1][];
        levels[0] = pixels;
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GlStateManager.bindTexture(this.pages[page]);
        TextureUtil.upload(TextureUtil.generateMipmaps(this.mipLevels, this.slotWidth, levels), this.slotWidth, this.slotHeight,
                slotX, slotY, false, false);
        if (this.ownsPages) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager.bindTexture(previous);
    }

    private int freeSlot() {
        long now = System.nanoTime();
        int oldest = -1;
        for (int slot = 0; slot < this.pageCount * this.slotsPerPage; slot++) {
            Entry entry = this.slots[slot];
            if (entry == null) return slot;
            if (entry.references == 0 && now - entry.lastUsed > IDLE_BEFORE_REUSE
                    && (oldest < 0 || entry.lastUsed < this.slots[oldest].lastUsed)) {
                oldest = slot;
            }
        }
        return oldest >= 0 ? oldest : this.addPage();
    }

    private int addPage() {
        if (!this.ownsPages || this.pageCount == this.pages.length) return -1;
        int texture = TextureUtil.genTextures();
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        TextureUtil.prepare(texture, this.mipLevels, this.width, this.height);
        GlStateManager.bindTexture(previous);
        this.pages[this.pageCount] = texture;
        return this.pageCount++ * this.slotsPerPage;
    }

    public void clear() {
        for (Entry entry : this.slots) {
            if (entry != null) entry.evicted = true;
        }
        Arrays.fill(this.slots, null);
        this.entries.clear();
        this.rejected.clear();
        if (this.ownsPages) {
            for (int page = 0; page < this.pageCount; page++) {
                GlStateManager.deleteTextures(this.pages[page]);
            }
            this.pageCount = 0;
        }
    }

    @FunctionalInterface
    interface PixelSource {
        int[] pixels(Identifier key) throws IOException;
    }

    public static final class Entry {
        private final Identifier key;
        private final BakedBlockEntities.Region region;
        private final int page;
        private final int slotX;
        private final int slotY;
        private volatile long lastUsed = System.nanoTime();
        private volatile boolean evicted;
        private int references;

        private Entry(Identifier key, BakedBlockEntities.Region region, int page, int slotX, int slotY) {
            this.key = key;
            this.region = region;
            this.page = page;
            this.slotX = slotX;
            this.slotY = slotY;
        }

        public BakedBlockEntities.Region region() {
            return this.region;
        }

        public int page() {
            return this.page;
        }

        public boolean use() {
            this.lastUsed = System.nanoTime();
            return !this.evicted;
        }

        public boolean acquire() {
            if (this.evicted) return false;
            this.references++;
            return true;
        }

        public void release() {
            if (!this.evicted && --this.references == 0) this.lastUsed = System.nanoTime();
        }
    }
}
