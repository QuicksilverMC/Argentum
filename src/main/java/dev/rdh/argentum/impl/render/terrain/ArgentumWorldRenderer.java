package dev.rdh.argentum.impl.render.terrain;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkTrackerHolder;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;

import dev.rdh.argentum.api.render.terrain.TerrainDrawTarget;
import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.blockentity.BakedBlockEntities;
import dev.rdh.argentum.impl.render.blockentity.BakedItemFrames;
import dev.rdh.argentum.impl.render.entity.EntityOcclusionCuller;
import dev.rdh.argentum.impl.render.entity.EntityGatherer;
import dev.rdh.argentum.impl.render.entity.EntityShadowBatch;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import dev.rdh.argentum.impl.render.matrix.ModelViewDeferral;
import dev.rdh.argentum.impl.render.particle.ParticleCapture;
import dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing;
import dev.rdh.argentum.impl.render.entity.instancing.ModelInstancer;
import dev.rdh.argentum.impl.render.environment.ArgentumCloudRenderer;
import dev.rdh.argentum.impl.render.environment.WeatherRenderer;
import dev.rdh.argentum.impl.render.environment.EndPortalRenderer;
import dev.rdh.argentum.impl.render.terrain.fog.ArgentumFogService;

import net.minecraft.block.entity.BeaconBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.entity.particle.Particle;
import net.minecraft.client.render.block.BlockLayer;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.projectile.WitherSkullEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.util.math.Box;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Provides an extension to vanilla's world renderer.
 */
public class ArgentumWorldRenderer extends SimpleWorldRenderer<World, ArgentumRenderSectionManager, BlockLayer, BlockEntity, Float> {
    private final EntityGatherer entityGatherer = new EntityGatherer();
    private final EntityOcclusionCuller entityOcclusionCuller = new EntityOcclusionCuller(this);
    private final EntityShadowBatch entityShadowBatch = new EntityShadowBatch();
    private final ModelViewDeferral modelViewDeferral = new ModelViewDeferral();
    private final NameTagBatch nameTagBatch = new NameTagBatch(this.modelViewDeferral);
    private final ParticleCapture particleCapture = new ParticleCapture();
    private final ModelInstancer modelInstancer = new ModelInstancer();
    private final EntityInstancing entityInstancing = new EntityInstancing(this.modelInstancer, this.modelViewDeferral);
    private final WeatherRenderer weatherRenderer = new WeatherRenderer();
    private final ArgentumCloudRenderer cloudRenderer = new ArgentumCloudRenderer(this);
    private final EndPortalRenderer endPortalRenderer = new EndPortalRenderer(this);
    private final ChunkProgramCache chunkPrograms = new ChunkProgramCache();

    private ChunkRenderMatrices matrices = null;
    private boolean freshMatrices;
    private boolean renderingBlockEntities;
    private final List<BlockEntity> bakeCandidates = new ArrayList<>();

    /**
     * @return The ArgentumWorldRenderer based on the current dimension
     */
    public static ArgentumWorldRenderer instance() {
        var instance = instanceNullable();

        if (instance == null) {
            throw new IllegalStateException("No renderer attached to active world");
        }

        return instance;
    }

    /**
     * @return The ArgentumWorldRenderer based on the current dimension, or null if none is attached
     */
    public static ArgentumWorldRenderer instanceNullable() {
        var world = Minecraft.getInstance().worldRenderer;

        return world == null ? null : world.argentum$getWorldRenderer();
    }

    public void setPlayerEdit(boolean playerEdit) {
        if (this.renderSectionManager != null) this.renderSectionManager.setPlayerEdit(playerEdit);
    }

    public void onMovingBlockChanged(BlockPos pos) {
        if (this.renderSectionManager != null) {
            this.renderSectionManager.scheduleMovingBlockRebuild(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        }
    }

    /**
     * Schedules rebuilds that never block the frame, for changes that happen every tick.
     */
    public void scheduleDeferredRebuildForBlockArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (this.renderSectionManager == null) return;
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int y = minY >> 4; y <= maxY >> 4; y++) {
                for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
                    this.renderSectionManager.scheduleDeferredRebuild(x, y, z);
                }
            }
        }
    }

    @Override
    public void setWorld(World world) {
        boolean leaving = world == null && this.world != null;
        super.setWorld(world);
        if (leaving) {
            try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
                this.entityShadowBatch.close(commandList);
                this.modelInstancer.close(commandList);
                this.weatherRenderer.close(commandList);
                this.endPortalRenderer.close();
                this.nameTagBatch.close(commandList);
            }
            this.chunkPrograms.delete();
        }
    }

    @Override
    protected void unloadWorld() {
        ArgentumFogService.INSTANCE.deleteSkyTexture();
        this.entityGatherer.clear();
        this.entityOcclusionCuller.clear();
        this.entityInstancing.discardBatch();
        this.nameTagBatch.discard();
        BakedBlockEntities.clearSlotSheets();
        super.unloadWorld();
    }

    @Override
    public void reload() {
        boolean reloadModels = this.modelInstancer.isInitialized();
        if (reloadModels || this.entityShadowBatch.isInitialized() || this.weatherRenderer.isInitialized() || this.endPortalRenderer.isInitialized()) {
            try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
                if (reloadModels) {
                    this.entityInstancing.discardBatch();
                    this.modelInstancer.reload(commandList);
                }
                this.entityShadowBatch.close(commandList);
                this.weatherRenderer.close(commandList);
                this.endPortalRenderer.close();
            }
        }
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            this.nameTagBatch.close(commandList);
        }
        BakedBlockEntities.clearSlotSheets();
        BakedItemFrames.forget(this.world);
        this.chunkPrograms.delete();
        super.reload();
    }

    public boolean isRenderingBlockEntities() {
        return this.renderingBlockEntities;
    }

    public ModelViewDeferral getModelViewDeferral() {
        return this.modelViewDeferral;
    }

    public EntityInstancing getEntityInstancing() {
        return this.entityInstancing;
    }

    public ParticleCapture getParticleCapture() {
        return this.particleCapture;
    }

    public NameTagBatch getNameTagBatch() {
        return this.nameTagBatch;
    }

    public EntityShadowBatch getEntityShadowBatch() {
        return this.entityShadowBatch;
    }

    public ModelInstancer getModelInstancer() {
        return this.modelInstancer;
    }

    public ArgentumCloudRenderer getCloudRenderer() {
        return this.cloudRenderer;
    }

    public EndPortalRenderer getEndPortalRenderer() {
        return this.endPortalRenderer;
    }

    public boolean renderWeather(Entity camera, int ticks, float tickDelta, float strength, int radius, float[] sizeX, float[] sizeZ) {
        RenderDevice.enterManagedCode();
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            return this.weatherRenderer.render(commandList, this.world, camera, ticks, tickDelta, strength, radius, sizeX, sizeZ);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    public void beginOutlineEntities() {
        if (!this.entityInstancing.isBatchActive()) return;
        this.flushEntityBatch();
        if (this.entityInstancing.resumeBatch()) this.entityInstancing.beginOutlines();
    }

    public void endOutlineEntities() {
        if (!this.entityInstancing.endOutlines()) return;
        this.flushEntityBatch();
        this.entityInstancing.resumeBatch();
    }

    private void flushEntityBatch() {
        RenderDevice.enterManagedCode();
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            this.entityInstancing.flush(commandList);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    public void beginEntityRendering() {
        this.entityShadowBatch.beginFrame();
        this.entityInstancing.beginBatch();
    }

    public boolean isRenderingWorld(World world) {
        return this.world == world;
    }

    public static CameraState captureCameraState(double ticks) {
        Entity viewEntity = Minecraft.getInstance().getCamera();

        Objects.requireNonNull(viewEntity, "Client must have view entity");

        double x = viewEntity.prevX + (viewEntity.x - viewEntity.prevX) * ticks;
        double y = viewEntity.prevY + (viewEntity.y - viewEntity.prevY) * ticks + (double) viewEntity.getEyeHeight();
        double z = viewEntity.prevZ + (viewEntity.z - viewEntity.prevZ) * ticks;

        float pitch = viewEntity.pitch;
        float yaw = viewEntity.yaw;
        float fogDistance = ArgentumFogService.INSTANCE.getFogCutoff();

        return new CameraState(x, y, z, pitch, yaw, fogDistance);
    }

    @Override
    public int getEffectiveRenderDistance() {
        return Minecraft.getInstance().options.viewDistance;
    }

    @Override
    public int getMinimumBuildHeight() {
        return 0;
    }

    @Override
    public int getMaximumBuildHeight() {
        return this.world.getHeight();
    }

    @Override
    public ChunkRenderMatrices createChunkRenderMatrices() {
        return Objects.requireNonNull(this.matrices, "Render matrices have not been captured");
    }

    @Override
    protected ArgentumRenderSectionManager createRenderSectionManager(CommandList commandList) {
        ChunkTrackerHolder.get(this.world).setRequiredNeighborRadius(Argentum.CONFIG.safeChunkEdges ? 1 : 0);
        TerrainDrawTarget target = Minecraft.getInstance().argentum$getTerrainDrawTarget();
        ChunkVertexType targetType = target == null ? null : target.vertexType();
        ChunkVertexType vertexType = targetType != null ? targetType : Argentum.CONFIG.vertexFormat.fallback().type;
        return ArgentumRenderSectionManager.create(vertexType, targetType != null, targetType != null && target.hasShadowPass(),
                this.world, this.renderDistance, commandList, this.chunkPrograms);
    }

    public void captureMatrices(FloatBuffer projection, FloatBuffer modelView) {
        this.matrices = new ChunkRenderMatrices(projection, modelView);
        this.freshMatrices = true;
    }

    public ChunkRenderMatrices takeFreshMatrices() {
        if (!this.freshMatrices) {
            return null;
        }
        this.freshMatrices = false;
        return this.matrices;
    }

    public boolean isEntityVisible(Entity entity) {
        if (!Argentum.CONFIG.entityCulling || this.entityInstancing.isShadowPass()) {
            return true;
        }

        var box = entity.getShape();
        if (!Double.isFinite(box.minX) || !Double.isFinite(box.minY) || !Double.isFinite(box.minZ)
                || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY) || !Double.isFinite(box.maxZ)) {
            return true;
        }

        return this.isEntitySectionVisible(box) && this.entityOcclusionCuller.isVisible(entity);
    }

    public static boolean hasNameTag(Entity entity) {
        return entity.shouldShowNameTag() || entity.hasCustomName() || entity instanceof PlayerEntity;
    }

    public boolean isEntitySectionVisible(net.minecraft.util.math.Box box) {
        return this.isBoxVisible(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    public int renderEntities(Entity camera, Culler culler, float tickDelta, double cameraX, double cameraY, double cameraZ) {
        Minecraft minecraft = Minecraft.getInstance();
        var dispatcher = minecraft.getEntityRenderDispatcher();
        boolean batching = this.entityInstancing.isBatchActive();
        List<Entity> entities = this.entityGatherer.getLoadedEntityList((ClientWorld)this.world,
                MathHelper.floor(cameraX) >> 4, MathHelper.floor(cameraZ) >> 4, this.getEffectiveRenderDistance() + 1);
        if (!this.entityInstancing.isShadowPass()) {
            this.entityOcclusionCuller.prepare(entities, camera, tickDelta, this.matrices, cameraX, cameraY, cameraZ);
        }

        int rendered = 0;
        boolean isSelfSleeping = minecraft.getCamera() instanceof LivingEntity living && living.isSleeping();
        BlockPos.Mutable entityBlockPos = new BlockPos.Mutable();
        this.nameTagBatch.begin(this.matrices.modelView());
        try {
            for (Entity entity : entities) {
                if (BakedItemFrames.fullyBaked(entity)) {
                    continue;
                }
                boolean inFrustum = dispatcher.shouldRender(entity, culler, cameraX, cameraY, cameraZ);
                boolean visible = inFrustum && this.isEntityVisible(entity);

                if (!visible && entity.rider != minecraft.player) {
                    if (entity instanceof WitherSkullEntity || (inFrustum && hasNameTag(entity))) {
                        dispatcher.renderNameTag(entity, tickDelta);
                    }
                    continue;
                }

                if (entity == minecraft.getCamera() && minecraft.options.perspective == 0 && !isSelfSleeping) {
                    continue;
                }

                if (entity.y >= 0.0 && entity.y < 256.0) {
                    entityBlockPos.set(MathHelper.floor(entity.x), MathHelper.floor(entity.y), MathHelper.floor(entity.z));
                    if (!this.world.isChunkLoaded(entityBlockPos)) {
                        continue;
                    }
                }

                rendered++;
                this.entityShadowBatch.setTopLevelEntity(entity);
                try {
                    dispatcher.render(entity, tickDelta);
                } finally {
                    this.entityShadowBatch.setTopLevelEntity(null);
                }
            }
        } catch (RuntimeException | Error exception) {
            this.entityInstancing.discardBatch();
            this.nameTagBatch.discard();
            throw exception;
        }
        RenderDevice.enterManagedCode();
        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            this.entityShadowBatch.flush(commandList);
            if (batching) {
                this.entityInstancing.flush(commandList);
            }
            this.entityInstancing.deleteReleased(commandList);
        } finally {
            RenderDevice.exitManagedCode();
        }
        this.entityInstancing.renderNameTags();
        this.nameTagBatch.end();
        return rendered;
    }

    public boolean isParticleVisible(Particle particle) {
        var box = this.cullableParticleBox(particle);
        return box == null || this.isBoxVisible(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    public boolean isParticleInFrustum(Particle particle) {
        Viewport viewport = this.getLastViewport();
        if (!Argentum.CONFIG.particleCulling || viewport == null || !(viewport.getFrustum() instanceof PlaneFrustum frustum)) {
            return true;
        }
        CameraTransform camera = viewport.getTransform();
        float x = (float)(particle.x - camera.intX) - camera.fracX;
        float y = (float)(particle.y - camera.intY) - camera.fracY;
        float z = (float)(particle.z - camera.intZ) - camera.fracZ;
        float halfWidth = particle.width / 2.0F;
        return frustum.testAab(x - halfWidth, y, z - halfWidth, x + halfWidth, y + particle.height, z + halfWidth);
    }

    private Box cullableParticleBox(Particle particle) {
        if (!Argentum.CONFIG.particleCulling || this.getLastViewport() == null) {
            return null;
        }

        var box = particle.getShape();
        if (!Double.isFinite(box.minX) || !Double.isFinite(box.minY) || !Double.isFinite(box.minZ)
                || !Double.isFinite(box.maxX) || !Double.isFinite(box.maxY) || !Double.isFinite(box.maxZ)) {
            return null;
        }
        return box;
    }

    @Override
    public int renderBlockEntities(Float partialTicks) {
        boolean batching = this.entityInstancing.resumeBatch();
        int count;
        try {
            this.renderingBlockEntities = true;
            count = super.renderBlockEntities(partialTicks);
        } catch (RuntimeException | Error exception) {
            this.entityInstancing.discardBatch();
            throw exception;
        } finally {
            this.renderingBlockEntities = false;
            this.endPortalRenderer.end();
        }
        if (batching) {
            RenderDevice.enterManagedCode();
            try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
                this.entityInstancing.flush(commandList);
            } finally {
                RenderDevice.exitManagedCode();
            }
        }
        BakedBlockEntities.prepare(this.bakeCandidates);
        this.bakeCandidates.clear();
        return count;
    }

    @Override
    protected void renderBlockEntityList(List<BlockEntity> list, boolean global, Float partialTicksBoxed) {
        float partialTicks = partialTicksBoxed;
        Viewport viewport = global && !this.isInShadowPass() ? this.currentViewport : null;
        for (int i = 0; i < list.size(); i++) {
            var blockEntity = list.get(i);
            if (viewport != null && blockEntity instanceof BeaconBlockEntity && !isBeamVisible(blockEntity.getPos(), viewport)) continue;
            if (blockEntity instanceof SkullBlockEntity || blockEntity instanceof SignBlockEntity) this.bakeCandidates.add(blockEntity);
            try {
                if (!this.endPortalRenderer.render(blockEntity, partialTicks)) {
                    BlockEntityRenderDispatcher.INSTANCE.render(blockEntity, partialTicks, -1);
                }
            } catch(RuntimeException e) {
                if(blockEntity.isRemoved()) {
                    Argentum.LOGGER.warn("Suppressing crash from invalid tile entity");
                } else {
                    throw e;
                }
            }
        }
    }

    private static boolean isBeamVisible(BlockPos pos, Viewport viewport) {
        return viewport.isBoxVisible(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, 256, pos.getZ() + 1);
    }
}
