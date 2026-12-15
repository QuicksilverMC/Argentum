package dev.rdh.argentum.impl.render.entity.instancing;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureAtlas;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import dev.rdh.argentum.api.render.instancing.BoxTemplate;
import dev.rdh.argentum.impl.ext.HttpTextureExtension;
import dev.rdh.argentum.api.render.instancing.ModelPartGeometry;
import dev.rdh.argentum.mixin.features.model.instancing.ModelPartAccessor;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

import java.util.function.Function;

public final class EntityCapture implements AutoCloseable {
    private static final Identifier ENCHANTMENT_GLINT_TEXTURE =
            new Identifier("textures/misc/enchanted_item_glint.png");

    private final EntityInstancing owner;
    private final Matrix4f arrowMatrix = new Matrix4f();
    private final Matrix4f boxMatrix = new Matrix4f();
    private final ReferenceOpenHashSet<ModelPart> glintParts = new ReferenceOpenHashSet<>();
    private final CapturedOverlay overlay = new CapturedOverlay();
    private final ObjectArrayList<ArmorPart> armorParts = new ObjectArrayList<>();
    private int armorPartCount;

    private final Matrix4fStack matrices = new Matrix4fStack(64);
    private final Matrix4fStack textureMatrices = new Matrix4fStack(8);
    private EntityCapture previous;
    private ModelGeometry model;
    private Identifier entityTexture;
    private Identifier boundTexture;
    private InstanceRenderPass pass;
    private InstanceKind kind;
    private int id;
    private boolean item;
    private boolean modelActive;
    private boolean recorded;
    private boolean player;
    private boolean translucentSkin;
    private boolean suppressFixedFunction;
    private boolean armorLayer;
    private boolean finished;
    private boolean modelPassSeen;
    private boolean itemPassSeen;
    private boolean itemInstanced;
    private boolean released;
    private int matrixMode;
    private int packedLight;
    private int itemGlintPass;
    private boolean glintActive;
    private final Vector4f color = new Vector4f();
    private float effectTime;
    private final Vector4f overlayColor = new Vector4f();
    private final Vector4f currentOverlayColor = new Vector4f();

    EntityCapture(EntityInstancing owner) {
        this.owner = owner;
    }

    public static EntityCapture current() {
        EntityInstancing instancing = EntityInstancing.current();
        return instancing == null ? null : instancing.activeCapture();
    }

    void open(EntityCapture previous) {
        this.previous = previous;
        this.finished = false;
        this.released = false;
    }

    void beginEntity(Model model, Identifier texture, boolean player, boolean preserveFixedFunction,
            int packedLight, float effectTime, float overlayRed, float overlayGreen, float overlayBlue,
            float overlayAlpha, int id) {
        this.kind = InstanceKind.ENTITY;
        this.id = id;
        this.item = false;
        this.model = this.owner.backend().model(model);
        this.entityTexture = texture;
        this.boundTexture = texture;
        this.pass = InstanceRenderPass.NORMAL;
        this.player = player;
        this.translucentSkin = player && HttpTextureExtension.hasTranslucency(texture);
        this.suppressFixedFunction = !preserveFixedFunction;
        this.packedLight = packedLight;
        this.effectTime = effectTime;
        this.overlayColor.set(overlayRed, overlayGreen, overlayBlue, overlayAlpha);
        this.resetState();
    }

    void beginBlockEntity(InstanceRenderPass pass, int packedLight, int id) {
        this.kind = InstanceKind.BLOCK_ENTITY;
        this.id = id;
        this.item = false;
        this.model = null;
        this.entityTexture = null;
        this.boundTexture = null;
        this.pass = pass;
        this.player = false;
        this.suppressFixedFunction = true;
        this.packedLight = packedLight;
        this.effectTime = 0.0F;
        this.overlayColor.set(0);
        this.resetState();
        this.modelActive = true;
    }

    void beginItem(ItemEntity entity, int packedLight, int id) {
        this.kind = InstanceKind.ITEM;
        this.id = id;
        this.item = true;
        this.model = null;
        this.entityTexture = null;
        this.boundTexture = TextureAtlas.BLOCKS_LOCATION;
        this.pass = InstanceRenderPass.ITEM;
        this.player = false;
        this.suppressFixedFunction = true;
        this.packedLight = packedLight;
        this.effectTime = entity.getAge();
        this.overlayColor.set(0);
        this.resetState();
        this.modelActive = true;
    }

    private void resetState() {
        this.matrices.clear();
        this.matrices.pushMatrix();
        this.textureMatrices.clear();
        this.matrixMode = GL11.GL_MODELVIEW;
        this.recorded = false;
        this.modelActive = false;
        this.armorLayer = false;
        this.modelPassSeen = false;
        this.itemPassSeen = false;
        this.itemInstanced = false;
        this.itemGlintPass = 0;
        this.glintActive = false;
        this.syncColor();
        this.currentOverlayColor.set(this.overlayColor);
        this.overlay.reset();
    }

    public CapturedOverlay overlay() {
        return this.overlay;
    }

    public void setOverlayColor(float red, float green, float blue, float alpha) {
        this.overlayColor.set(red, green, blue, alpha);
        this.currentOverlayColor.set(this.overlayColor);
    }

    public void renderSolid() {
        this.pass = InstanceRenderPass.SOLID;
    }

    public boolean firstModelPass() {
        if (this.modelPassSeen) {
            return false;
        }
        this.modelPassSeen = true;
        return true;
    }

    public void beginModel() {
        if (this.finished || this.model == null) {
            return;
        }
        this.boundTexture = this.entityTexture;
        this.model.begin();
        this.modelActive = true;
        this.currentOverlayColor.set(this.overlayColor);
        this.pass = this.fade(this.pass);
    }

    public void endModel() {
        this.modelActive = false;
    }

    public boolean beginLayer(Object layer, LivingEntity entity) {
        InstanceRenderPass layerPass = EntityLayerSupport.pass(layer, entity);
        if (this.finished || layerPass == null || !this.modelPassSeen) {
            return false;
        }
        this.syncColor();
        this.pass = this.fade(layerPass);
        this.armorLayer = layer instanceof AbstractArmorLayer;
        this.armorPartCount = 0;
        this.currentOverlayColor.set(this.overlayColor);
        this.glintParts.clear();
        this.itemGlintPass = 0;
        this.model.begin();
        this.modelActive = true;
        return true;
    }

    private void syncColor() {
        GlStateManager.Color current = GlStateManager.COLOR;
        if (current.r >= 0.0F) {
            this.color.set(current.r, current.g, current.b, current.a);
        } else {
            this.color.set(1);
        }
    }

    private InstanceRenderPass fade(InstanceRenderPass pass) {
        return pass.isBase() && this.color.w < 1.0F && GlStateManager.BLEND.state.enabled ? InstanceRenderPass.TRANSLUCENT : pass;
    }

    public void endLayer() {
        this.modelActive = false;
        this.pass = InstanceRenderPass.NORMAL;
        this.armorLayer = false;
        this.color.set(1);
    }

    public boolean deferNameTag(LivingEntityRenderer<?> renderer, LivingEntity entity,
            double x, double y, double z) {
        if (this.finished || !this.recorded) {
            return false;
        }
        this.owner.nameTags().add(renderer, entity, x, y, z, this.packedLight);
        return true;
    }

    public boolean record(ModelPart part, float scale) {
        if (!this.modelActive) {
            return false;
        }
        this.recordPart(part, scale);
        return true;
    }

    public boolean recordItem(BakedModel model, ItemStack item, int color) {
        if (!this.modelActive) {
            return false;
        }
        InstanceRenderPass previousPass = this.pass;
        InstanceGeometry geometry;
        if (item != null && color == -1) {
            if (this.itemPassSeen) {
                // a mod is drawing the item again with a different subset of its layers (old animations keeps the
                // glint on the base layer that way). our geometry is the whole model, so both passes draw everything
                this.owner.noteItemLayerPass();
            }
            this.itemPassSeen = true;
            if (this.owner.itemLayerPassDetected() && this.owner.backend().isLayeredItem(model)) {
                this.itemInstanced = false;
                return false;
            }
            this.pass = this.item ? InstanceRenderPass.ITEM : InstanceRenderPass.ITEM_NO_CULL;
            geometry = this.owner.backend().item(model, item);
            // the glint is depth-tested against the item with GL_EQUAL, so it can only be instanced if the item
            // was: a vanilla-drawn item and an instanced glint do not produce bit-identical depth
            this.itemInstanced = geometry != null;
        } else if (item == null && this.glintActive && this.itemInstanced && this.itemGlintPass < 2) {
            int glintPass = this.itemGlintPass++;
            this.owner.backend().captureItemGlintMatrix(glintPass, this.textureMatrices);
            geometry = this.owner.backend().fixedItem(model, color);
            if (glintPass == 1) return geometry != null;
            this.pass = InstanceRenderPass.ITEM_GLINT;
        } else {
            return false;
        }
        if (geometry == null) {
            this.pass = previousPass;
            return false;
        }
        this.submit(geometry, this.matrices);
        if (item != null) {
            this.pass = previousPass;
        }
        return true;
    }

    public void beginItemRender() {
        this.itemPassSeen = false;
    }

    public void beginGlint() {
        this.glintActive = true;
        this.itemGlintPass = 0;
    }

    public void endGlint() {
        this.glintActive = false;
    }

    public boolean recordBlock(BakedModel model, float brightness, float red, float green, float blue) {
        if (!this.modelActive) {
            return false;
        }
        InstanceGeometry geometry = this.owner.backend().block(model, brightness, red, green, blue);
        return geometry != null && this.submit(geometry, this.matrices);
    }

    boolean recordArrow(ArrowEntity arrow, double x, double y, double z, float tickDelta, Identifier texture) {
        this.boundTexture = texture;
        this.arrowMatrix.set(this.matrices);
        this.owner.transformArrow(this.arrowMatrix, arrow, x, y, z, tickDelta);
        return this.submit(this.owner.backend().arrow(), this.arrowMatrix);
    }

    public boolean pushMatrix() {
        if (this.tracksTexture()) this.textureMatrices.pushMatrix();
        if (!this.tracksModelView()) {
            return false;
        }
        this.matrices.pushMatrix();
        return this.suppressFixedFunction;
    }

    public boolean popMatrix() {
        if (this.tracksTexture()) this.textureMatrices.popMatrix();
        if (!this.tracksModelView()) {
            return false;
        }
        this.matrices.popMatrix();
        return this.suppressFixedFunction;
    }

    public boolean translate(float x, float y, float z) {
        if (this.tracksTexture()) this.textureMatrices.translate(x, y, z);
        if (!this.tracksModelView()) {
            return false;
        }
        this.matrices.translate(x, y, z);
        return this.suppressFixedFunction;
    }

    public boolean rotate(float angle, float x, float y, float z) {
        boolean texture = this.tracksTexture();
        if (!texture && !this.tracksModelView()) {
            return false;
        }
        float length = (float)Math.sqrt(x * x + y * y + z * z);
        if (length != 0.0F) {
            (texture ? this.textureMatrices : this.matrices).rotate((float)Math.toRadians(angle), x / length, y / length, z / length);
        }
        return !texture && this.suppressFixedFunction;
    }

    public boolean scale(float x, float y, float z) {
        if (this.tracksTexture()) this.textureMatrices.scale(x, y, z);
        if (!this.tracksModelView()) {
            return false;
        }
        this.matrices.scale(x, y, z);
        return this.suppressFixedFunction;
    }

    public void loadIdentity() {
        if (this.tracksTexture()) this.textureMatrices.identity();
    }

    public void setMatrixMode(int mode) {
        this.matrixMode = mode;
    }

    public void setColor(float red, float green, float blue, float alpha) {
        this.color.set(red, green, blue, alpha);
    }

    public void setTexture(Identifier texture) {
        this.boundTexture = texture;
        if (this.modelActive && this.armorLayer) {
            this.pass = ENCHANTMENT_GLINT_TEXTURE.equals(texture)
                    ? InstanceRenderPass.GLINT : InstanceRenderPass.NORMAL;
            if (this.pass != InstanceRenderPass.GLINT) this.armorPartCount = 0;
        }
    }

    public boolean replayArmorGlint() {
        if (!this.modelActive || !this.armorLayer || this.pass != InstanceRenderPass.GLINT || this.armorPartCount == 0) {
            return false;
        }
        for (int i = 0; i < this.armorPartCount; i++) {
            ArmorPart part = this.armorParts.get(i);
            this.submit(part.geometry, part.matrix, part.box);
        }
        this.armorPartCount = 0;
        return true;
    }

    public void finish() {
        if (!this.finished) {
            this.owner.finish(this);
        }
    }

    @Override
    public void close() {
        if (!this.released) {
            this.owner.release(this);
        }
    }

    EntityCapture previous() {
        return this.previous;
    }

    boolean recorded() {
        return this.recorded;
    }

    boolean isPlayer() {
        return !this.item && this.player;
    }

    public boolean isModelActive() {
        return this.modelActive;
    }

    public boolean capturesGlint() {
        return this.modelActive && (this.armorLayer || this.itemInstanced);
    }

    void markFinished() {
        this.finished = true;
        this.modelActive = false;
        this.suppressFixedFunction = false;
    }

    void markReleased() {
        this.markFinished();
        this.released = true;
        this.previous = null;
        this.model = null;
        this.entityTexture = null;
        this.boundTexture = null;
    }

    private boolean submit(InstanceGeometry geometry, Matrix4f matrix) {
        return this.submit(geometry, matrix, null);
    }

    private boolean submit(InstanceGeometry geometry, Matrix4f matrix, BoxTemplate box) {
        if (this.armorLayer && this.pass != InstanceRenderPass.GLINT) {
            if (this.armorPartCount == this.armorParts.size()) this.armorParts.add(new ArmorPart());
            this.armorParts.get(this.armorPartCount++).set(geometry, matrix, box);
        }
        boolean submitted = this.owner.backend().submit(geometry, this.boundTexture, this.pass, matrix,
                this.packedLight, this.color, this.effectTime, this.currentOverlayColor, box, this.kind, this.id
        );
        this.recorded |= submitted;
        return submitted;
    }

    private void recordPart(ModelPart part, float scale) {
        if (part.invisible || !part.visible) {
            return;
        }
        if (this.pass == InstanceRenderPass.GLINT && !this.glintParts.add(part)) {
            return;
        }
        InstanceRenderPass previousPass = this.pass;
        if (this.pass == InstanceRenderPass.NORMAL && this.player && this.translucentSkin && isPlayerOverlay(part)) {
            this.pass = InstanceRenderPass.TRANSLUCENT;
        }
        Identifier previousTexture = this.boundTexture;
        if (part.argentum$getTexture() != null) {
            this.boundTexture = part.argentum$getTexture();
        }
        this.pushMatrix();
        this.translate(part.translateX + part.x * scale, part.translateY + part.y * scale, part.translateZ + part.z * scale);
        if (part.rotationZ != 0.0F || part.rotationY != 0.0F || part.rotationX != 0.0F) {
            this.matrices.rotateZYX(part.rotationZ, part.rotationY, part.rotationX);
        }
        Vector3f partScale = part.argentum$getScale();
        if (partScale.x != 1.0F || partScale.y != 1.0F || partScale.z != 1.0F) {
            this.matrices.scale(partScale);
        }

        if (part.argentum$areBoxesVisible()) {
            ModelPartGeometry geometry = customGeometry(part, this.boundTexture);
            if (geometry != null) {
                this.submit(this.owner.backend().geometry(geometry), this.matrices.scale(scale, this.boxMatrix));
            } else if (!part.boxes.isEmpty() && !this.submitBoxes(part, scale)) {
                this.submit(this.modelFor(part).getGeometry(part, scale), this.matrices);
            }
        }
        if (part.children != null) {
            for (int i = 0; i < part.children.size(); i++) {
                this.recordPart(part.children.get(i), scale);
            }
        }
        this.popMatrix();
        this.boundTexture = previousTexture;
        this.pass = previousPass;
    }

    private static boolean isPlayerOverlay(ModelPart part) {
        return ((ModelPartAccessor) part).argentum$getModel() instanceof PlayerModel model
                && (part == model.hat || part == model.jacket || part == model.leftSleeve
                || part == model.rightSleeve || part == model.leftPants || part == model.rightPants);
    }

    private static ModelPartGeometry customGeometry(ModelPart part, Identifier texture) {
        Function<Identifier, ModelPartGeometry> source = part.argentum$getGeometrySource();
        if (source == null) {
            return null;
        }
        ModelPartGeometry geometry = source.apply(texture);
        return geometry == ModelPartGeometry.PENDING ? null : geometry;
    }

    private ModelGeometry modelFor(ModelPart part) {
        return this.model != null ? this.model
                : this.owner.backend().model(((ModelPartAccessor)part).argentum$getModel());
    }

    private boolean submitBoxes(ModelPart part, float scale) {
        // the box matrix stretches the shared cube, which hides any other non-uniform scale from the shader's normals
        if (!isSimilarity(this.matrices)) {
            return false;
        }
        BoxTemplate[] templates = this.owner.backend().boxTemplates(part);
        if (templates == null) {
            return false;
        }
        for (BoxTemplate template : templates) {
            this.matrices.translate(template.originX() * scale, template.minY() * scale, template.minZ() * scale, this.boxMatrix)
                    .scale(template.spanX() * scale, template.spanY() * scale, template.spanZ() * scale);
            this.submit(this.owner.backend().boxGeometry(template.flipped()), this.boxMatrix, template);
        }
        return true;
    }

    private static boolean isSimilarity(Matrix4f m) {
        float x = m.m00() * m.m00() + m.m01() * m.m01() + m.m02() * m.m02();
        float y = m.m10() * m.m10() + m.m11() * m.m11() + m.m12() * m.m12();
        float z = m.m20() * m.m20() + m.m21() * m.m21() + m.m22() * m.m22();
        float tolerance = 1.0E-4F * Math.max(x, Math.max(y, z));
        return Math.abs(x - y) <= tolerance && Math.abs(y - z) <= tolerance
                && Math.abs(m.m00() * m.m10() + m.m01() * m.m11() + m.m02() * m.m12()) <= tolerance
                && Math.abs(m.m10() * m.m20() + m.m11() * m.m21() + m.m12() * m.m22()) <= tolerance
                && Math.abs(m.m00() * m.m20() + m.m01() * m.m21() + m.m02() * m.m22()) <= tolerance;
    }

    private boolean tracksModelView() {
        return !this.finished && this.matrixMode == GL11.GL_MODELVIEW;
    }

    private boolean tracksTexture() {
        return !this.finished && this.matrixMode == GL11.GL_TEXTURE;
    }

    private static final class ArmorPart {
        private final Matrix4f matrix = new Matrix4f();
        private InstanceGeometry geometry;
        private BoxTemplate box;

        private void set(InstanceGeometry geometry, Matrix4f matrix, BoxTemplate box) {
            this.geometry = geometry;
            this.matrix.set(matrix);
            this.box = box;
        }
    }
}
