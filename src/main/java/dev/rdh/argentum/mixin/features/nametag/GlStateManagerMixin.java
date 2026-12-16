package dev.rdh.argentum.mixin.features.nametag;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.rdh.argentum.impl.render.entity.NameTagBatch;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.FloatBuffer;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Inject(method = "matrixMode", at = @At("HEAD"))
    private static void argentum$trackNameTagMatrixMode(int mode, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null) batch.matrixMode(mode);
    }

    @Inject(method = "pushMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$pushNameTagMatrix(CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.pushMatrix()) ci.cancel();
    }

    @Inject(method = "popMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$popNameTagMatrix(CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.popMatrix()) ci.cancel();
    }

    @Inject(method = "loadIdentity", at = @At("HEAD"), cancellable = true)
    private static void argentum$loadNameTagIdentity(CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.loadIdentity()) ci.cancel();
    }

    @Inject(method = "translatef", at = @At("HEAD"), cancellable = true)
    private static void argentum$translateNameTag(float x, float y, float z, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.translate(x, y, z)) ci.cancel();
    }

    @Inject(method = "translated", at = @At("HEAD"), cancellable = true)
    private static void argentum$translateNameTag(double x, double y, double z, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.translate((float)x, (float)y, (float)z)) ci.cancel();
    }

    @Inject(method = "rotatef", at = @At("HEAD"), cancellable = true)
    private static void argentum$rotateNameTag(float angle, float x, float y, float z, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.rotate(angle, x, y, z)) ci.cancel();
    }

    @Inject(method = "scalef", at = @At("HEAD"), cancellable = true)
    private static void argentum$scaleNameTag(float x, float y, float z, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.scale(x, y, z)) ci.cancel();
    }

    @Inject(method = "scaled", at = @At("HEAD"), cancellable = true)
    private static void argentum$scaleNameTag(double x, double y, double z, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.scale((float)x, (float)y, (float)z)) ci.cancel();
    }

    @Inject(method = "multMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$multiplyNameTag(FloatBuffer matrix, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null && batch.multiply(matrix)) ci.cancel();
    }

    @WrapWithCondition(method = "depthMask", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glDepthMask(Z)V", remap = false))
    private static boolean argentum$deferNameTagDepthMask(boolean mask) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch == null || !batch.defers()) return true;
        batch.deferDepthMask(mask);
        return false;
    }

    @WrapWithCondition(method = "color4f", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V", remap = false))
    private static boolean argentum$deferNameTagColor(float red, float green, float blue, float alpha) {
        NameTagBatch batch = NameTagBatch.capturing();
        return batch == null || !batch.defers();
    }

    @Inject(method = "activeTexture", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GLX;activeTexture(I)V"))
    private static void argentum$loadNameTagBeforeUnit(int texture, CallbackInfo ci) {
        NameTagBatch batch = NameTagBatch.capturing();
        if (batch != null) batch.load();
    }
}
