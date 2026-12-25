package dev.rdh.cera.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rdh.argentum.api.render.instancing.BoxTemplate;
import dev.rdh.argentum.impl.render.entity.instancing.InstanceGeometry;
import dev.rdh.argentum.impl.render.entity.instancing.InstanceKind;
import dev.rdh.argentum.impl.render.entity.instancing.InstanceRenderPass;
import dev.rdh.argentum.impl.render.entity.instancing.ModelInstancer;
import dev.rdh.cera.entity.EntityContext;
import dev.rdh.cera.modules.EmissiveTextures;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.model.BakedModel;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;

import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.joml.Matrix4f;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ModelInstancer.class, remap = false)
public abstract class ModelInstancerMixin {
    @Shadow
    public abstract boolean submit(InstanceGeometry geometry, Identifier texture, InstanceRenderPass pass, Matrix4f matrix, int packedLight, Vector4fc color, float effectTime, Vector4fc overlayColor, BoxTemplate box, InstanceKind kind, int id);

    // the batch can be drawn in the middle of an entity, which must not pick the variants of the textures in it or
    // count their emissive textures as its own
    @WrapMethod(method = "flush")
    private ModelInstancer.BatchStats cera$flushWithoutEntity(CommandList commandList, Operation<ModelInstancer.BatchStats> original) {
        EntityContext context = Minecraft.getInstance().getEntityRenderDispatcher().cera$getEntityContext();
        EmissiveTextures emissive = Minecraft.getInstance().getTextureManager().cera$getEmissiveTextures();
        Entity entity = context.current();
        int rendering = emissive.suspendRender();
        context.begin(null);
        try {
            return original.call(commandList);
        } finally {
            context.begin(entity);
            emissive.endRender(rendering);
        }
    }

    @Inject(method = "supportsItem", at = @At("HEAD"), cancellable = true)
    private void cera$drawCustomGlintItemsDirectly(BakedModel model, ItemStack item, CallbackInfoReturnable<Boolean> cir) {
        if (cera$hasCustomGlint(item)) cir.setReturnValue(false);
    }

    @Inject(method = "item", at = @At("HEAD"), cancellable = true)
    private void cera$skipCustomGlintItemGeometry(BakedModel model, ItemStack item, CallbackInfoReturnable<InstanceGeometry> cir) {
        if (cera$hasCustomGlint(item)) cir.setReturnValue(null);
    }

    @Unique
    private static boolean cera$hasCustomGlint(ItemStack item) {
        return item != null && item.getItem() != null && item.hasEnchantmentGlint() && !Minecraft.getInstance().cera$getCustomItems().effects(item).isEmpty();
    }

    @Inject(method = "submit", at = @At("TAIL"))
    private void cera$renderEmissives(InstanceGeometry geometry, Identifier texture, InstanceRenderPass pass, Matrix4f matrix, int packedLight, Vector4fc color, float effectTime, Vector4fc overlayColor, BoxTemplate box, InstanceKind kind, int id, CallbackInfoReturnable<Boolean> cir) {
		if(!pass.isBase()) return;
		Identifier overlay = Minecraft.getInstance().getTextureManager().cera$getEmissiveTextures().emissiveTexture(texture);
		if(overlay == null) return;
		this.submit(geometry, overlay, InstanceRenderPass.EMISSIVE_REPLACE, matrix,
				packedLight, color, effectTime, overlayColor, box, kind, id);
	}
}
