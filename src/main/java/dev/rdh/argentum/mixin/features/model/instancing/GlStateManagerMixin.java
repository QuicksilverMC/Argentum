package dev.rdh.argentum.mixin.features.model.instancing;

import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.rdh.argentum.impl.render.entity.instancing.EntityCapture;
import dev.rdh.argentum.impl.render.entity.instancing.EntityInstancing;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Inject(method = "bindTexture", at = @At("HEAD"))
    private static void argentum$dropDeferredTexture(int texture, CallbackInfo ci) {
        EntityInstancing instancing = EntityInstancing.current();
        if (instancing != null) instancing.dropDeferredTexture();
    }

    @Inject(method = "callList", at = @At("HEAD"))
    private static void argentum$applyDeferredTexture(int list, CallbackInfo ci) {
        EntityInstancing instancing = EntityInstancing.current();
        if (instancing != null) instancing.applyDeferredTexture();
    }

    @Inject(method = "matrixMode", at = @At("HEAD"))
    private static void celeritas$captureEntityMatrixMode(int mode, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.setMatrixMode(mode);
    }

    @Inject(method = "loadIdentity", at = @At("HEAD"))
    private static void celeritas$loadEntityTextureIdentity(CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.loadTextureIdentity();
    }

    @Inject(method = "color4f", at = @At("HEAD"))
    private static void celeritas$captureEntityColor(float red, float green, float blue, float alpha, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.setColor(red, green, blue, alpha);
    }

    @Inject(method = "color3f", at = @At("HEAD"))
    private static void celeritas$captureEntityColor(float red, float green, float blue, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.setColor(red, green, blue, 1.0F);
    }

    @Inject(method = "pushMatrix", at = @At("HEAD"))
    private static void celeritas$pushEntityTexture(CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.pushTexture();
    }

    @Inject(method = "popMatrix", at = @At("HEAD"))
    private static void celeritas$popEntityTexture(CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.popTexture();
    }

    @Inject(method = "translatef", at = @At("HEAD"))
    private static void celeritas$translateEntityTexture(float x, float y, float z, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.translateTexture(x, y, z);
    }

    @Inject(method = "translated", at = @At("HEAD"))
    private static void celeritas$translateEntityTexture(double x, double y, double z, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.translateTexture((float)x, (float)y, (float)z);
    }

    @Inject(method = "rotatef", at = @At("HEAD"))
    private static void celeritas$rotateEntityTexture(float angle, float x, float y, float z, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.rotateTexture(angle, x, y, z);
    }

    @Inject(method = "scalef", at = @At("HEAD"))
    private static void celeritas$scaleEntityTexture(float x, float y, float z, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.scaleTexture(x, y, z);
    }

    @Inject(method = "scaled", at = @At("HEAD"))
    private static void celeritas$scaleEntityTexture(double x, double y, double z, CallbackInfo ci) {
        EntityCapture capture = EntityCapture.current();
        if (capture != null) capture.scaleTexture((float)x, (float)y, (float)z);
    }
}
