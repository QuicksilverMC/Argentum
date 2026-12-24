package dev.rdh.argentum.impl.render.entity.instancing;

import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.matrix.ModelViewDeferral;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.block.entity.BannerRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.ChestRenderer;
import net.minecraft.client.render.block.entity.EnchantingTableRenderer;
import net.minecraft.client.render.block.entity.EnderChestRenderer;
import net.minecraft.client.render.block.entity.SkullRenderer;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.entity.Entities;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.resource.Identifier;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.MemoryStack;

import java.util.ArrayDeque;

public final class EntityInstancing {
    private final ModelInstancer backend;
    private final ModelViewDeferral modelViewDeferral;
    private final ArrayDeque<EntityCapture> captures = new ArrayDeque<>();
    private final DeferredNameTags nameTags = new DeferredNameTags();
    private final Matrix4f arrowMatrix = new Matrix4f();
    private final Vector4f arrowColor = new Vector4f(1.0F);
    private final Vector4f arrowOverlayColor = new Vector4f(0.0F);

    private EntityCapture activeCapture;
    private int entityCount;
    private int playerCount;
    private int instanceCount;
    private int drawCount;
    private int textureCount;
    private String inactiveReason = "waiting";
    private boolean outlines;
    private int deferredTexture = -1;
    private int deferredTextureUnit;

    public EntityInstancing(ModelInstancer backend, ModelViewDeferral modelViewDeferral) {
        this.modelViewDeferral = modelViewDeferral;
        this.backend = backend;
    }

    private boolean overlayPassDetected;
    private int layerDepth;
    private boolean layerBlended;
    private final Reference2ObjectOpenHashMap<Class<?>, IntOpenHashSet> blendedLayers = new Reference2ObjectOpenHashMap<>();
    private int displayEntityDepth;

    public boolean overlayPassDetected() {
        return this.overlayPassDetected;
    }

    public void noteOverlayPass() {
        this.overlayPassDetected = true;
    }

    private boolean itemLayerPassDetected;

    /** Whether some mod splits an item's layers across separate draws, learned the first time we see it happen. */
    boolean itemLayerPassDetected() {
        return this.itemLayerPassDetected;
    }

    void noteItemLayerPass() {
        this.itemLayerPassDetected = true;
    }

    public static EntityInstancing current() {
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instanceNullable();
        return renderer == null ? null : renderer.getEntityInstancing();
    }

    public boolean beginBatch() {
        this.outlines = false;
        this.resetCaptures();
        this.nameTags.clear();
        this.entityCount = 0;
        this.playerCount = 0;
        this.instanceCount = 0;
        this.drawCount = 0;
        this.textureCount = 0;
        if (!Argentum.CONFIG.entityInstancing) {
            this.inactiveReason = "disabled by config";
            return false;
        }
        if (!this.backend.beginBatch()) {
            this.inactiveReason = "unsupported";
            return false;
        }
        return true;
    }


    // like beginBatch(), but keeps the frame's name tags and counts
    public boolean resumeBatch() {
        this.resetCaptures();
        return Argentum.CONFIG.entityInstancing && this.backend.beginBatch();
    }

    public boolean capturesOutlines() {
        return this.outlines;
    }

    public void beginOutlines() {
        this.outlines = true;
    }

    public boolean endOutlines() {
        boolean outlines = this.outlines;
        this.outlines = false;
        return outlines;
    }

    public boolean isBatchActive() {
        return this.displayEntityDepth == 0 && this.backend.isBatchActive();
    }

    public boolean usesStandardAttributes() {
        return this.backend.usesStandardAttributes();
    }

    public boolean isShadowPass() {
        return this.backend.isShadowPass();
    }

    public void setShadowPass(boolean shadowPass) {
        this.backend.setShadowPass(shadowPass);
    }

    private int idOf(Entity entity) {
        return this.usesStandardAttributes() ? Entities.getId(entity) : 0;
    }

    public EntityCapture beginEntity(Entity entity, Model model, Identifier texture, boolean player, int packedLight, float effectTime, float overlayRed, float overlayGreen, float overlayBlue,
            float overlayAlpha) {
        if (!this.isBatchActive() || model == null || texture == null || this.activeCapture != null) {
            return null;
        }
        EntityCapture capture = this.acquire();
        capture.beginEntity(model, texture, player, packedLight, effectTime,
                overlayRed, overlayGreen, overlayBlue, overlayAlpha, this.idOf(entity)
        );
        return capture;
    }

    public InstanceRenderPass passFor(BlockEntityRenderer<?> renderer) {
        return renderer == null ? null : bePass(renderer);
    }

    public EntityCapture beginBlockEntity(BlockEntity blockEntity, InstanceRenderPass pass, int packedLight) {
        if (!this.isBatchActive()) {
            return null;
        }
        EntityCapture capture = this.acquire();
        capture.beginBlockEntity(pass, packedLight, this.usesStandardAttributes()
                ? Block.getId(blockEntity.getBlock()) << 4 | blockEntity.getBlockMetadata() & 15 : 0);
        return capture;
    }

    public EntityCapture beginItemEntity(ItemEntity entity, BakedModel model, int packedLight) {
        if (!this.isBatchActive() || entity.getItem() == null || this.activeCapture != null
                || !this.backend.supportsItem(model, entity.getItem())
                || this.itemLayerPassDetected && this.backend.isLayeredItem(model)) {
            return null;
        }
        EntityCapture capture = this.acquire();
        capture.beginItem(entity, packedLight, this.idOf(entity));
        return capture;
    }

    public void beginDisplayEntity() {
        this.displayEntityDepth++;
    }

    public void endDisplayEntity() {
        this.displayEntityDepth--;
    }

    /** {@return whether this had to draw the batch} */
    public boolean beginLayerRender(Object layer, LivingEntity entity) {
        if (this.layerDepth++ == 0) this.layerBlended = false;
        IntOpenHashSet blended = this.blendedLayers.get(layer.getClass());
        if (blended == null || !blended.contains(entity.getNetworkId()) || this.isShadowPass()
                || !this.isBatchActive() || !this.backend.hasInstances()) {
            return false;
        }
        this.flushBehind(entity);
        return true;
    }

    public void endLayerRender(Object layer, LivingEntity entity) {
        this.layerDepth--;
        if (this.layerBlended && EntityLayerSupport.pass(layer, entity) == null) {
            this.blendedLayers.computeIfAbsent(layer.getClass(), ignored -> new IntOpenHashSet()).add(entity.getNetworkId());
        }
    }

    // A layer we can't capture draws right away, while the bodies wait for the end of the batch. If it blends, they have
    // to be there first: it would blend with whatever is behind them, and its depth would cut them out. The layer's own
    // state is no place to draw the batch in, so this goes by whether the layer has blended on this entity before.
    private void flushBehind(LivingEntity entity) {
        this.applyDeferredTexture();
        ModelViewDeferral.loadCurrent();
        EntityCapture capture = this.activeCapture;
        GlStateManager.Color color = GlStateManager.COLOR;
        float red = color.r;
        float green = color.g;
        float blue = color.b;
        float alpha = color.a;
        boolean blend = GlStateManager.BLEND.state.enabled;
        boolean cull = GlStateManager.CULL.state.enabled;
        int unit = GlStateManager.texture;
        int texture = GlStateManager.TEXTURES[0].texture;
        ArgentumWorldRenderer renderer = ArgentumWorldRenderer.instance();

        this.activeCapture = null;
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GL11.glLoadMatrixf(renderer.createChunkRenderMatrices().modelView().get(stack.mallocFloat(16)));
            renderer.flushEntityBatch();
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
            this.activeCapture = capture;
        }
        this.backend.resumeBatch(this.idOf(entity));

        color.r = red;
        color.g = green;
        color.b = blue;
        color.a = alpha;
        if (blend) GlStateManager.enableBlend();
        if (!cull) GlStateManager.disableCull();
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        GlStateManager.bindTexture(texture);
        GlStateManager.activeTexture(GLX.GL_TEXTURE0 + unit);
    }

    /** Called before a draw that doesn't go through the batch. */
    public void beforeImmediateDraw() {
        this.applyDeferredTexture();
        if (this.layerDepth > 0 && GlStateManager.BLEND.state.enabled) this.layerBlended = true;
    }

    public boolean recordArrow(ArrowEntity arrow, double x, double y, double z, float tickDelta,
            Identifier texture, int packedLight) {
        if (this.activeCapture != null && this.activeCapture.isModelActive()) {
            return this.activeCapture.recordArrow(arrow, x, y, z, tickDelta, texture);
        }
        // A layer renders its arrows at the origin and puts the placement in the matrix stack instead. Without a
        // capture tracking that stack there is nothing here to place them by, and the identity matrix below would
        // drop them at the camera entity's feet, so leave those to the fixed function pipeline.
        if (this.layerDepth > 0) {
            return false;
        }
        if (!this.isBatchActive()) {
            return false;
        }
        this.transformArrow(this.arrowMatrix.identity(), arrow, x, y, z, tickDelta);
        if (!this.backend.submit(this.backend.arrow(), texture, InstanceRenderPass.CULL_BACK, this.arrowMatrix,
                packedLight, this.arrowColor, arrow.ticks + tickDelta, this.arrowOverlayColor, null,
                InstanceKind.ENTITY, this.idOf(arrow))) {
            return false;
        }
        this.entityCount++;
        return true;
    }

    void transformArrow(Matrix4f matrix, ArrowEntity arrow, double x, double y, double z, float tickDelta) {
        matrix.translate((float)x, (float)y, (float)z)
                .rotateY((float)Math.toRadians(arrow.lastYaw + (arrow.yaw - arrow.lastYaw) * tickDelta - 90.0F))
                .rotateZ((float)Math.toRadians(arrow.lastPitch + (arrow.pitch - arrow.lastPitch) * tickDelta));
        float shake = arrow.shake - tickDelta;
        if (shake > 0.0F) {
            matrix.rotateZ((float)Math.toRadians(-(float)Math.sin(shake * 3.0F) * shake));
        }
        matrix.rotateX((float)Math.toRadians(45.0F)).scale(0.05625F).translate(-4.0F, 0.0F, 0.0F);
    }

    public void flush(CommandList commandList) {
        this.applyDeferredTexture();
        ModelInstancer.BatchStats stats = this.backend.flush(commandList);
        this.instanceCount += stats.instances();
        this.drawCount += stats.draws();
        this.textureCount += stats.textures();
        this.inactiveReason = null;
    }

    public void deleteReleased(CommandList commandList) {
        this.backend.deleteReleased(commandList);
    }

    public void renderNameTags() {
        this.nameTags.render();
    }

    public void discardBatch() {
        this.applyDeferredTexture();
        this.resetCaptures();
        this.nameTags.clear();
        this.blendedLayers.clear();
        this.backend.discardBatch();
    }

    public String getDebugString() {
        // only the debug overlay ever reads this, so it is not worth formatting every flush
        if (this.inactiveReason != null) {
            return "Entity instancing: " + this.inactiveReason;
        }
        return "Entity instancing: %d entities (%d players) | %d parts | %d draws | %d textures".formatted(
                this.entityCount, this.playerCount, this.instanceCount, this.drawCount, this.textureCount
        );
    }

    ModelInstancer backend() {
        return this.backend;
    }

    public boolean deferTexture(int texture) {
        if (this.activeCapture == null || this.usesStandardAttributes()) {
            return false;
        }
        if (this.deferredTexture >= 0 && this.deferredTextureUnit != GlStateManager.texture) {
            this.applyDeferredTexture();
        }
        this.deferredTextureUnit = GlStateManager.texture;
        this.deferredTexture = texture == GlStateManager.TEXTURES[GlStateManager.texture].texture ? -1 : texture;
        return true;
    }

    public void dropDeferredTexture() {
        if (this.deferredTextureUnit == GlStateManager.texture) {
            this.deferredTexture = -1;
        }
    }

    public void applyDeferredTexture() {
        int texture = this.deferredTexture;
        if (texture < 0 || GL11.glGetInteger(GL11.GL_LIST_INDEX) != 0) {
            return;
        }
        this.deferredTexture = -1;
        int unit = GlStateManager.texture;
        GlStateManager.activeTexture(GLX.GL_TEXTURE0 + this.deferredTextureUnit);
        GlStateManager.bindTexture(texture);
        GlStateManager.activeTexture(GLX.GL_TEXTURE0 + unit);
    }

    ModelViewDeferral modelViewDeferral() {
        return this.modelViewDeferral;
    }

    EntityCapture activeCapture() {
        return this.activeCapture;
    }

    DeferredNameTags nameTags() {
        return this.nameTags;
    }

    void finish(EntityCapture capture) {
        if (capture != this.activeCapture) {
            return;
        }
        this.activeCapture = capture.previous();
        if (capture.recorded()) {
            this.entityCount++;
            if (capture.isPlayer()) {
                this.playerCount++;
            }
        }
        capture.markFinished();
    }

    void release(EntityCapture capture) {
        this.finish(capture);
        capture.markReleased();
        this.captures.addFirst(capture);
    }

    private EntityCapture acquire() {
        EntityCapture capture = this.captures.pollFirst();
        if (capture == null) {
            capture = new EntityCapture(this);
        }
        capture.open(this.activeCapture);
        this.activeCapture = capture;
        return capture;
    }

    private void resetCaptures() {
        while (this.activeCapture != null) {
            EntityCapture capture = this.activeCapture;
            this.activeCapture = capture.previous();
            capture.markReleased();
            this.captures.addFirst(capture);
        }
    }

    public static int packedLight(Entity entity, float tickDelta) {
        return entity.isOnFire() ? 0xF000F0 : entity.getLightLevel(tickDelta);
    }

    // a renderer that draws anything other than model parts has its ffp calls swallowed
    static InstanceRenderPass bePass(BlockEntityRenderer<?> renderer) {
        Class<?> type = renderer.getClass();
        if (type == SkullRenderer.class) {
            // skull outer layers are drawn double sided
            return InstanceRenderPass.NO_CULL;
        }
        return type == ChestRenderer.class
                || type == EnderChestRenderer.class
                || type == BannerRenderer.class
                || type == EnchantingTableRenderer.class
                ? InstanceRenderPass.CULL_BACK : null;
    }
}
