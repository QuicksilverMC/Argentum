package dev.rdh.argentum.impl.render.entity.instancing;

import net.minecraft.client.render.model.ModelPart;

import dev.rdh.argentum.api.render.instancing.BoxTemplate;
import dev.rdh.argentum.api.render.instancing.InstanceDrawTarget;
import dev.rdh.argentum.api.render.instancing.InstanceObserver;
import dev.rdh.argentum.api.render.instancing.ModelPartGeometry;
import dev.rdh.argentum.api.render.instancing.TextureArrayManager;
import dev.rdh.argentum.impl.Argentum;
import dev.rdh.argentum.impl.render.terrain.fog.ArgentumFogService;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.GlShader;
import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkFogMode;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4fc;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.system.Platform;

import java.util.EnumMap;
import java.util.Map;

public final class ModelInstancer {
    private final InstanceBatcher batcher = new InstanceBatcher();
    private final BakedItemGeometryCache itemGeometry = new BakedItemGeometryCache();
    private final TextureArrayManager textureArrays = new TextureArrayManager();
    private final StandardVertexStream standardVertices = new StandardVertexStream();
    private final Reference2ReferenceOpenHashMap<ChunkShaderComponent.Factory<?>, GlProgram<InstanceShader>> programs =
            new Reference2ReferenceOpenHashMap<>();
    private final Reference2ReferenceOpenHashMap<ChunkShaderComponent.Factory<?>, GlProgram<InstanceShader>> glintPrograms =
            new Reference2ReferenceOpenHashMap<>();

    private boolean initialized;
    private boolean supported;
    private boolean textureArraysSupported;
    private boolean batchActive;
    private InstanceDrawTarget drawTarget;
    private boolean standardAttributes;
    private boolean shadowPass;
    private int frame;
    private int textureFrame;
    private int selectedFrame = -1;
    private int selectedTextureLayer;
    private InstanceKind selectedKind;
    private int selectedId;
    private int instanceCount;
    private Identifier selectedTexture;
    private InstanceRenderPass selectedPass;
    private InstanceBatcher.TextureBatch selectedTextureBatch;
    private final EnumMap<InstanceRenderPass, Reference2ObjectOpenHashMap<Identifier, Selected>> selections = new EnumMap<>(InstanceRenderPass.class);
    private int selectionsFrame = -1;
    private ArrowGeometry arrowGeometry;

    public boolean beginBatch() {
        if (!this.startBatch()) {
            return false;
        }
        this.textureFrame++;
        this.batcher.expireIdle();
        return true;
    }

    // a frame can have many batches, so nothing in here may age the caches
    private boolean startBatch() {
        if (!this.initialize()) {
            return false;
        }

        this.instanceCount = 0;
        this.frame++;
        this.batchActive = true;
        this.drawTarget = Minecraft.getInstance().argentum$getInstanceDrawTarget();
        this.standardAttributes = this.drawTarget != null && this.drawTarget.active();
        return true;
    }

    public boolean usesStandardAttributes() {
        return this.standardAttributes;
    }

    public boolean isShadowPass() {
        return this.shadowPass;
    }

    public void setShadowPass(boolean shadowPass) {
        this.shadowPass = shadowPass;
    }

    public boolean isBatchActive() {
        return this.batchActive;
    }

    boolean hasInstances() {
        return this.instanceCount != 0;
    }

    /** Starts the next batch in the middle of an entity, whose shader ID the flush may have replaced. */
    void resumeBatch(int entityId) {
        if (this.startBatch() && this.standardAttributes) this.drawTarget.beginDraw(InstanceKind.ENTITY, entityId);
    }

    public ModelGeometry model(Model model) {
        return this.batcher.model(model);
    }

    public boolean isLayeredItem(BakedModel model) {
        return this.itemGeometry.isLayered(model);
    }

    public void captureItemGlintMatrix(int pass, Matrix4fc matrix) {
        this.batcher.captureItemGlintMatrix(pass, matrix);
    }

    public boolean supportsItem(BakedModel model, ItemStack item) {
        return this.itemGeometry.supportsItem(model, item);
    }

    public InstanceGeometry item(BakedModel model, ItemStack item) {
        return this.itemGeometry.getItem(model, item);
    }

    public InstanceGeometry fixedItem(BakedModel model, int color) {
        return this.itemGeometry.getFixed(model, color);
    }

    public InstanceGeometry block(BakedModel model, float brightness, float red, float green, float blue) {
        return this.itemGeometry.getBlock(model, brightness, red, green, blue);
    }

    public InstanceGeometry arrow() {
        if (this.arrowGeometry == null) {
            this.arrowGeometry = new ArrowGeometry();
        }
        return this.arrowGeometry;
    }

    private final Reference2ReferenceOpenHashMap<ModelPartGeometry, PartGeometry> customGeometries = new Reference2ReferenceOpenHashMap<>();
    private final ObjectArrayList<PartGeometry> releasedGeometries = new ObjectArrayList<>();

    public InstanceGeometry geometry(ModelPartGeometry geometry) {
        return this.customGeometries.computeIfAbsent(geometry, (ModelPartGeometry key) -> new PartGeometry(key));
    }

    public void release(ModelPartGeometry geometry) {
        PartGeometry released = this.customGeometries.remove(geometry);
        if (released != null) {
            this.releasedGeometries.add(released);
        }
    }

    public void deleteReleased(CommandList commandList) {
        if (this.releasedGeometries.isEmpty()) {
            return;
        }
        for (PartGeometry geometry : this.releasedGeometries) {
            this.batcher.forget(geometry);
            geometry.delete(commandList);
        }
        this.releasedGeometries.clear();
    }

    private final BoxGeometry[] boxGeometries = new BoxGeometry[2];
    private final Reference2ReferenceOpenHashMap<ModelPart, BoxTemplate[]> boxTemplates = new Reference2ReferenceOpenHashMap<>();
    private static final BoxTemplate[] NOT_BOXES = new BoxTemplate[0];

    public InstanceGeometry boxGeometry(boolean mirrored) {
        int index = mirrored ? 1 : 0;
        if (this.boxGeometries[index] == null) {
            this.boxGeometries[index] = new BoxGeometry(mirrored);
        }
        return this.boxGeometries[index];
    }

    /** {@return the part's boxes reduced to templates, or null if any of them is not a plain cuboid} */
    public BoxTemplate[] boxTemplates(ModelPart part) {
        BoxTemplate[] cached = this.boxTemplates.get(part);
        if (cached == null) {
            cached = NOT_BOXES;
            BoxTemplate[] templates = new BoxTemplate[part.boxes.size()];
            for (int i = 0; i < templates.length; i++) {
                templates[i] = BoxTemplate.of(part, part.boxes.get(i));
                if (templates[i] == null) {
                    templates = null;
                    break;
                }
            }
            if (templates != null) {
                cached = templates;
            }
            this.boxTemplates.put(part, cached);
        }
        return cached == NOT_BOXES ? null : cached;
    }

    public boolean submit(InstanceGeometry geometry, Identifier texture, InstanceRenderPass pass, Matrix4f matrix,
                          int packedLight, Vector4fc color, float effectTime, Vector4fc overlayColor,
                          BoxTemplate box, InstanceKind kind, int id) {
        if (!this.batchActive || geometry == null || texture == null) {
            return false;
        }
        if (this.shadowPass && !pass.isBase()) {
            return true;
        }

        InstanceBatcher.TextureBatch textureBatch = this.selectTexture(texture, pass, kind, id);
        textureBatch.add(geometry, matrix, packedLight & 0xFFFF, packedLight >>> 16,
                this.selectedTextureLayer, color, effectTime, overlayColor, box
        );
        this.instanceCount++;

        return true;
    }

    public BatchStats flush(CommandList commandList) {
        if (!this.batchActive) {
            return BatchStats.EMPTY;
        }

        this.batchActive = false;
        if (this.instanceCount == 0) {
            this.batcher.clear();
            return BatchStats.EMPTY;
        }

        InstanceObserver observer = Minecraft.getInstance().argentum$getInstanceObserver();
        if (observer != null) {
            try {
                this.batcher.observe(observer);
            } catch (RuntimeException exception) {
                Minecraft.getInstance().argentum$setInstanceObserver(null);
                Argentum.LOGGER.error("Instance observer removed after a failure", exception);
            }
        }

        if (this.standardAttributes) {
            return this.flushStandard(commandList);
        }

        GlProgram<InstanceShader> program;
        try {
            program = this.getProgram();
        } catch (RuntimeException exception) {
            this.supported = false;
            Argentum.LOGGER.error("Model instancing disabled after a shader failure", exception);
            this.batcher.clear();
            return BatchStats.EMPTY;
        }
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        GlStateManager.enableCull();
        GlStateManager.cullFace(GL11.GL_BACK);
        program.bind();
        program.getInterface().setUniforms();
        int previousArray = this.textureArraysSupported ? this.textureArrays.bindFallback() : 0;
        boolean failed = false;
        InstanceBatcher.Stats stats;
        try {
            stats = this.batcher.render(commandList, program, this.glintPrograms.get(ArgentumFogService.INSTANCE.getFogMode()));
        } catch (RuntimeException exception) {
            failed = true;
            this.supported = false;
            Argentum.LOGGER.error("Model instancing disabled after a geometry failure", exception);
            stats = new InstanceBatcher.Stats(0, 0);
        } finally {
            if (this.textureArraysSupported) {
                this.textureArrays.restore(previousArray);
            }
            if (failed) {
                GlStateManager.depthMask(true);
                GlStateManager.depthFunc(GL11.GL_LEQUAL);
                GlStateManager.disableBlend();
                GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            }
            program.unbind();
            GlStateManager.enableCull();
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.batcher.clear();
        }
        return new BatchStats(this.instanceCount, stats.draws(), stats.textures());
    }

    private BatchStats flushStandard(CommandList commandList) {
        GlStateManager.activeTexture(GLX.GL_TEXTURE0);
        GlStateManager.enableCull();
        GlStateManager.cullFace(GL11.GL_BACK);
        GlStateManager.enableAlphaTest();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        InstanceBatcher.Stats stats;
        try {
            stats = this.batcher.renderStandard(commandList, this.drawTarget, this.standardVertices);
        } catch (RuntimeException exception) {
            this.supported = false;
            Argentum.LOGGER.error("Model instancing disabled after a geometry failure", exception);
            stats = InstanceBatcher.Stats.EMPTY;
            GlStateManager.depthMask(true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.disableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        } finally {
            this.standardVertices.end(commandList);
            GlStateManager.enableCull();
            GlStateManager.COLOR.r = -1.0F;
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.batcher.clear();
        }
        return new BatchStats(this.instanceCount, stats.draws(), stats.textures());
    }

    public void discardBatch() {
        this.batchActive = false;
        this.batcher.clear();
    }

    public void reload(CommandList commandList) {
        this.close(commandList);
    }

    public void close(CommandList commandList) {
        this.discardBatch();
        this.batcher.delete(commandList);
        this.standardVertices.delete(commandList);
        this.itemGeometry.delete(commandList);
        for (int i = 0; i < this.boxGeometries.length; i++) {
            if (this.boxGeometries[i] != null) {
                this.boxGeometries[i].delete(commandList);
                this.boxGeometries[i] = null;
            }
        }
        this.boxTemplates.clear();
        this.releasedGeometries.addAll(this.customGeometries.values());
        this.customGeometries.clear();
        this.deleteReleased(commandList);
        if (this.arrowGeometry != null) {
            this.arrowGeometry.delete(commandList);
            this.arrowGeometry = null;
        }
        this.deletePrograms();
        this.textureArrays.delete();
        this.initialized = false;
        this.supported = false;
        this.textureArraysSupported = false;
        this.selectedFrame = -1;
        this.selectedTexture = null;
        this.selectedPass = null;
        this.selections.clear();
        this.selectedTextureBatch = null;
    }

    public boolean isInitialized() {
        return this.initialized;
    }

    private InstanceBatcher.TextureBatch selectTexture(Identifier texture, InstanceRenderPass pass, InstanceKind kind, int id) {
        if (!this.standardAttributes) {
            kind = InstanceKind.ENTITY;
            id = 0;
        }
        if (this.selectedFrame == this.frame && this.selectedPass == pass && this.selectedKind == kind
                && this.selectedId == id && (texture == this.selectedTexture || texture.equals(this.selectedTexture))) {
            return this.selectedTextureBatch;
        }

        Reference2ObjectOpenHashMap<Identifier, Selected> selections = null;
        if (!this.standardAttributes) {
            if (this.selectionsFrame != this.frame) {
                this.selections.values().forEach(Map::clear);
                this.selectionsFrame = this.frame;
            }
            selections = this.selections.computeIfAbsent(pass, ignored -> new Reference2ObjectOpenHashMap<>());
            Selected selected = selections.get(texture);
            if (selected != null) {
                this.selectedTextureLayer = selected.layer();
                this.selectedTextureBatch = selected.batch();
                this.rememberSelection(texture, pass, kind, id);
                return this.selectedTextureBatch;
            }
        }

        TextureArrayManager.Selection selection = null;
        if (this.textureArraysSupported && !this.standardAttributes && !TextureAtlas.BLOCKS_LOCATION.equals(texture)) {
            try {
                selection = this.textureArrays.select(texture, this.textureFrame);
            } catch (RuntimeException exception) {
                this.textureArraysSupported = false;
                Argentum.LOGGER.warn("Texture arrays disabled after a copy failure", exception);
            }
        }
        if (selection != null) {
            this.selectedTextureLayer = selection.layer();
            this.selectedTextureBatch = this.batcher.texture(selection.pool(), pass);
        } else {
            this.selectedTextureLayer = 0;
            this.selectedTextureBatch = this.batcher.texture(texture, kind, id, pass);
        }
        if (selections != null) selections.put(texture, new Selected(this.selectedTextureBatch, this.selectedTextureLayer));
        this.rememberSelection(texture, pass, kind, id);
        return this.selectedTextureBatch;
    }

    private void rememberSelection(Identifier texture, InstanceRenderPass pass, InstanceKind kind, int id) {
        this.selectedFrame = this.frame;
        this.selectedTexture = texture;
        this.selectedPass = pass;
        this.selectedKind = kind;
        this.selectedId = id;
    }

    private record Selected(InstanceBatcher.TextureBatch batch, int layer) {
    }

    private boolean initialize() {
        if (this.initialized) {
            return this.supported;
        }

        this.initialized = true;
        var capabilities = GL.getCapabilities();
        this.supported = capabilities.GL_ARB_draw_instanced
                && capabilities.GL_ARB_instanced_arrays
                && capabilities.OpenGL20;
        if (!this.supported) {
            Argentum.LOGGER.warn("Model instancing disabled: required OpenGL extensions are missing");
            return false;
        }

        try {
            try {
                this.textureArraysSupported = this.textureArrays.initialize();
            } catch (RuntimeException exception) {
                Argentum.LOGGER.warn("Texture arrays unavailable", exception);
            }
            try {
                this.getProgram();
            } catch (RuntimeException exception) {
                if (!this.textureArraysSupported) {
                    throw exception;
                }
                Argentum.LOGGER.warn("Texture-array shader unavailable", exception);
                this.deletePrograms();
                this.textureArrays.delete();
                this.textureArraysSupported = false;
                this.getProgram();
            }
            Argentum.LOGGER.info("Model instancing enabled");
        } catch (RuntimeException exception) {
            this.supported = false;
            this.deletePrograms();
            this.textureArrays.delete();
            Argentum.LOGGER.error("Model instancing failed to initialize", exception);
        }
        return this.supported;
    }

    private GlProgram<InstanceShader> getProgram() {
        if (this.programs.isEmpty()) {
            for (ChunkFogMode fogMode : ArgentumFogService.GL_FOG_MODES) {
                this.programs.put(fogMode, this.createProgram(fogMode, false));
                this.glintPrograms.put(fogMode, this.createProgram(fogMode, true));
            }
        }
        return this.programs.get(ArgentumFogService.INSTANCE.getFogMode());
    }

    private void deletePrograms() {
        this.programs.values().forEach(GlProgram::delete);
        this.programs.clear();
        this.glintPrograms.values().forEach(GlProgram::delete);
        this.glintPrograms.clear();
    }

    private GlProgram<InstanceShader> createProgram(ChunkShaderComponent.Factory<?> fogFactory, boolean glint) {
        GlProgram<InstanceShader> program = this.linkProgram(fogFactory, glint);
        program.bind();
        try {
            program.getInterface().initialize();
        } catch (RuntimeException exception) {
            program.delete();
            throw exception;
        } finally {
            program.unbind();
        }
        return program;
    }

    private GlProgram<InstanceShader> linkProgram(ChunkShaderComponent.Factory<?> fogFactory, boolean glint) {
        ShaderConstants.Builder constants = ShaderConstants.builder().addAll(fogFactory.getDefines());
        if (glint) {
            constants.add("GLINT");
        }
        if (this.textureArraysSupported) {
            constants.add("TEXTURE_ARRAY");
        }
        if (Platform.get() == Platform.MACOSX) {
            constants.add("APPLE_RESCALE_NORMAL");
        }
        ShaderConstants shaderConstants = constants.build();
        GlShader[] shaders = {
                ShaderLoader.loadShader(ShaderType.VERTEX, "argentum:entity_instancing.vert", shaderConstants),
                ShaderLoader.loadShader(ShaderType.FRAGMENT, "argentum:entity_instancing.frag", shaderConstants)
        };
        try {
            GlProgram.Builder builder = GlProgram.builder("argentum:model_instancing");
            for (GlShader shader : shaders) {
                builder.attachShader(shader);
            }
            return builder
                    .bindAttributes(InstancedVertexFormats.ENTITY_VERTEX, 0)
                    .bindAttributes(InstancedVertexFormats.ENTITY_INSTANCE, InstancedVertexFormats.ENTITY_VERTEX.getAttributes().size())
                    .link(context -> new InstanceShader(context, this.textureArraysSupported, fogFactory));
        } finally {
            for (GlShader shader : shaders) {
                shader.delete();
            }
        }
    }

    public record BatchStats(int instances, int draws, int textures) {
        private static final BatchStats EMPTY = new BatchStats(0, 0, 0);
    }
}
