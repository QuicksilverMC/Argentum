package dev.rdh.argentum.impl.render.terrain;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.entity.Entity;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionTicker;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.sprite.GenericSectionSpriteTicker;
import org.embeddedt.embeddium.impl.util.iterator.ByteIterator;

import dev.rdh.argentum.impl.Argentum;

import java.util.List;
import java.util.function.Consumer;

/**
 * {@link SectionTicker} that wraps {@link GenericSectionSpriteTicker} and optionally
 * restricts animated terrain sprite updates to sections within {@code maxAnimationDistance}
 * chunks of the camera.
 */
public class DistanceSectionSpriteTicker implements SectionTicker {
    private final GenericSectionSpriteTicker<TextureAtlasSprite> delegate;
    private final Consumer<TextureAtlasSprite> markActive;

    private volatile List<ChunkRenderList> lastRenderLists;
    private volatile ReferenceOpenHashSet<TextureAtlasSprite> nearbySprites = new ReferenceOpenHashSet<>();
    private volatile int lastDistance = -1;
    private volatile int lastCamChunkX = Integer.MIN_VALUE;
    private volatile int lastCamChunkZ = Integer.MIN_VALUE;

    public DistanceSectionSpriteTicker(Consumer<TextureAtlasSprite> markActive) {
        this.markActive = markActive;
        this.delegate = new GenericSectionSpriteTicker<>(markActive);
    }

    @Override
    public void onRenderListUpdated(List<ChunkRenderList> renderLists) {
        // Keep the delegate up to date so switching back to Unlimited works immediately.
        this.delegate.onRenderListUpdated(renderLists);
        this.lastRenderLists = renderLists;

        if (Argentum.CONFIG.animateOnlyVisibleTextures && Argentum.CONFIG.maxAnimationDistance < 17) {
            this.rebuildNearbySprites(renderLists);
        }
    }

    @Override
    public void tickVisibleRenders() {
        if (!Argentum.CONFIG.animateOnlyVisibleTextures) {
            return;
        }

        if (Argentum.CONFIG.maxAnimationDistance >= 17) {
            this.delegate.tickVisibleRenders();
            return;
        }

        List<ChunkRenderList> lists = this.lastRenderLists;
        if (lists != null) {
            Entity cam = getCameraEntity();
            if (cam != null) {
                int camCX = ((int) Math.floor(cam.x)) >> 4;
                int camCZ = ((int) Math.floor(cam.z)) >> 4;
                if (this.lastDistance != Argentum.CONFIG.maxAnimationDistance
                        || this.lastCamChunkX != camCX
                        || this.lastCamChunkZ != camCZ) {
                    this.rebuildNearbySprites(lists);
                }
            }
        }

        for (TextureAtlasSprite sprite : this.nearbySprites) {
            this.markActive.accept(sprite);
        }
    }

    @Override
    public String getDebugString() {
        if (Argentum.CONFIG.maxAnimationDistance >= 17) {
            return this.delegate.getDebugString();
        }
        return "Animated Sprites: " + this.nearbySprites.size() + " (<= " + Argentum.CONFIG.maxAnimationDistance + " ch)";
    }

    private void rebuildNearbySprites(List<ChunkRenderList> renderLists) {
        if (renderLists == null) {
            return;
        }

        Entity cam = getCameraEntity();
        if (cam == null) {
            return;
        }

        int camCX = ((int) Math.floor(cam.x)) >> 4;
        int camCZ = ((int) Math.floor(cam.z)) >> 4;
        int maxDist = Argentum.CONFIG.maxAnimationDistance;

        ReferenceOpenHashSet<TextureAtlasSprite> nearby = new ReferenceOpenHashSet<>();
        for (ChunkRenderList renderList : renderLists) {
            if (renderList == null || renderList.getSectionsWithSpritesCount() == 0) {
                continue;
            }

            RenderRegion region = renderList.getRegion();
            ByteIterator iter = renderList.sectionsWithSpritesIterator();
            if (region == null || iter == null) {
                continue;
            }

            while (iter.hasNext()) {
                RenderSection section = region.getSection(iter.nextByteAsInt());
                if (section == null) {
                    continue;
                }

                if (Math.max(Math.abs(section.getChunkX() - camCX), Math.abs(section.getChunkZ() - camCZ)) <= maxDist
                        && section.getBuiltContext() instanceof MinecraftBuiltRenderSectionData<?, ?> data
                        && data.animatedSprites != null) {
                    for (Object obj : data.animatedSprites) {
                        if (obj instanceof TextureAtlasSprite sprite) {
                            nearby.add(sprite);
                        }
                    }
                }
            }
        }

        this.nearbySprites = nearby;
        this.lastDistance = maxDist;
        this.lastCamChunkX = camCX;
        this.lastCamChunkZ = camCZ;
    }

    private static Entity getCameraEntity() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return null;
        }
        Entity cam = mc.getCamera();
        return cam != null ? cam : mc.player;
    }
}
