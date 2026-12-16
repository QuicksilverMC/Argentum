package dev.rdh.argentum.mixin.features.matrix;

import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import dev.rdh.argentum.impl.render.matrix.DeferredModelView;
import dev.rdh.argentum.impl.render.matrix.ModelViewDeferral;

import java.nio.FloatBuffer;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerMixin {
    @Inject(method = "matrixMode", at = @At("HEAD"))
    private static void argentum$trackMatrixMode(int mode, CallbackInfo ci) {
        ModelViewDeferral deferral = ModelViewDeferral.active();
        if (deferral != null) deferral.setMatrixMode(mode);
    }

    @Inject(method = "pushMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferPush(CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.pushMatrix()) ci.cancel();
    }

    @Inject(method = "popMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferPop(CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.popMatrix()) ci.cancel();
    }

    @Inject(method = "loadIdentity", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferIdentity(CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.loadIdentity()) ci.cancel();
    }

    @Inject(method = "translatef", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferTranslate(float x, float y, float z, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.translate(x, y, z)) ci.cancel();
    }

    @Inject(method = "translated", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferTranslate(double x, double y, double z, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.translate((float)x, (float)y, (float)z)) ci.cancel();
    }

    @Inject(method = "rotatef", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferRotate(float angle, float x, float y, float z, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.rotate(angle, x, y, z)) ci.cancel();
    }

    @Inject(method = "scalef", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferScale(float x, float y, float z, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.scale(x, y, z)) ci.cancel();
    }

    @Inject(method = "scaled", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferScale(double x, double y, double z, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.scale((float)x, (float)y, (float)z)) ci.cancel();
    }

    @Inject(method = "multMatrix", at = @At("HEAD"), cancellable = true)
    private static void argentum$deferMultiply(FloatBuffer matrix, CallbackInfo ci) {
        DeferredModelView view = ModelViewDeferral.current();
        if (view != null && view.multiply(matrix)) ci.cancel();
    }

    @Inject(method = "callList", at = @At("HEAD"))
    private static void argentum$loadBeforeList(int list, CallbackInfo ci) {
        ModelViewDeferral.loadCurrent();
    }

    @Inject(method = "getFloat", at = @At("HEAD"))
    private static void argentum$loadBeforeRead(int name, FloatBuffer buffer, CallbackInfo ci) {
        if (name == GL11.GL_MODELVIEW_MATRIX) ModelViewDeferral.loadCurrent();
    }
}
