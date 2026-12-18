package dev.rdh.argentum.mixin.features.font;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.resource.Identifier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import dev.rdh.argentum.impl.ext.TextRendererExtension;
import dev.rdh.argentum.impl.render.gui.TextBatcher;

@Mixin(TextRenderer.class)
public abstract class TextRendererMixin implements TextRendererExtension {
    @Shadow
    private int[] characterWidths;

    @Final
    @Shadow
    private Identifier fontLocation;

    @Shadow
    @Final
    private TextureManager textureManager;

    @Shadow
    private float x;

    @Shadow
    private float y;

    @Shadow
    private boolean unicode;

    @Shadow
    private int color;

    @Shadow
    private int[] colors;

    @Shadow
    private boolean obfuscated;

    @Shadow
    private boolean bold;

    @Shadow
    private boolean italic;

    @Shadow
    private boolean underlined;

    @Shadow
    private boolean strikethrough;

    @Shadow
    private boolean bidirectional;

    @Shadow
    private float r;

    @Shadow
    private float g;

    @Shadow
    private float b;

    @Shadow
    private float a;

    @Unique
    private final TextBatcher argentum$batcher = new TextBatcher();

    @Unique
    private boolean argentum$shadowPending;

    @Unique
    private boolean argentum$skipMainLayer;

    @Unique
    private int argentum$shadowColor;

    @Unique
    private float argentum$shadowAdvance;

    @Unique
    private int argentum$shadowEndStyle;

    @Unique
    private int argentum$shadowEndColor;

    @Unique
    private float argentum$shadowEndRed;

    @Unique
    private float argentum$shadowEndGreen;

    @Unique
    private float argentum$shadowEndBlue;

    @Override
    public TextBatcher argentum$getBatcher() {
        return this.argentum$batcher;
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void argentum$readWidths(CallbackInfo ci) {
        this.argentum$batcher.readWidths(this.fontLocation, this.characterWidths);
    }

    // the callbackinfos in these two injections both are inlined by C2, do not replace with overwrite
    @Inject(method = "getWidth(Ljava/lang/String;)I", at = @At("HEAD"), cancellable = true)
    private void argentum$stringWidth(String text, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(this.argentum$batcher.stringWidth(text, this.unicode));
    }

    @Inject(method = "getWidth(C)I", at = @At("HEAD"), cancellable = true)
    private void argentum$charWidth(char chr, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(Math.round(this.argentum$batcher.charWidth(chr, this.unicode)));
    }

    @Inject(method = {"reload", "setUnicode"}, at = @At("RETURN"))
    private void argentum$clearCaches(CallbackInfo ci) {
        this.argentum$batcher.clearCaches();
    }

    @WrapMethod(method = "draw(Ljava/lang/String;FFIZ)I")
    private int argentum$drawShadowed(String text, float x, float y, int color, boolean shadow, Operation<Integer> original) {
        boolean pending = this.argentum$shadowPending;
        boolean skip = this.argentum$skipMainLayer;
        int shadowColor = this.argentum$shadowColor;
        float advance = this.argentum$shadowAdvance;
        int endStyle = this.argentum$shadowEndStyle;
        int endColor = this.argentum$shadowEndColor;
        float endRed = this.argentum$shadowEndRed;
        float endGreen = this.argentum$shadowEndGreen;
        float endBlue = this.argentum$shadowEndBlue;
        this.argentum$shadowPending = shadow && text != null;
        this.argentum$skipMainLayer = false;
        try {
            return original.call(text, x, y, color, shadow);
        } finally {
            this.argentum$shadowPending = pending;
            this.argentum$skipMainLayer = skip;
            this.argentum$shadowColor = shadowColor;
            this.argentum$shadowAdvance = advance;
            this.argentum$shadowEndStyle = endStyle;
            this.argentum$shadowEndColor = endColor;
            this.argentum$shadowEndRed = endRed;
            this.argentum$shadowEndGreen = endGreen;
            this.argentum$shadowEndBlue = endBlue;
        }
    }

    @Unique
    private boolean argentum$drawShadowedLayer(String text) {
        this.argentum$shadowPending = false;
        int color = this.argentum$shadowColor;
        int shade = this.argentum$batcher.shadowShade(text, color, this.colors, this.unicode);
        if (shade == 0) return false;

        float red = (color >> 16 & 0xFF) / 255.0F;
        float green = (color >> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        float alpha = (color >>> 24) / 255.0F;
        GlStateManager.color4f(red, green, blue, alpha);
        this.argentum$batcher.setColor(red, green, blue, alpha);
        float advance = this.argentum$batcher.beginShadowed(text, shade, this.x - 1.0F, this.y - 1.0F, this.textureManager,
                this.colors, this.unicode);
        this.argentum$shadowAdvance = advance;
        this.argentum$shadowEndStyle = this.argentum$batcher.endStyle();
        this.argentum$shadowEndColor = this.argentum$batcher.endColor();
        this.argentum$shadowEndRed = this.argentum$batcher.red();
        this.argentum$shadowEndGreen = this.argentum$batcher.green();
        this.argentum$shadowEndBlue = this.argentum$batcher.blue();
        this.argentum$skipMainLayer = true;
        this.argentum$advanceShadowed();
        return true;
    }

    @Unique
    private void argentum$advanceShadowed() {
        this.x += this.argentum$shadowAdvance;
        this.argentum$setStyle(this.argentum$shadowEndStyle);
        if (this.argentum$shadowEndColor != -1) this.color = this.argentum$shadowEndColor;
    }

    @Inject(method = "drawLayer(Ljava/lang/String;FFIZ)I", at = @At("HEAD"))
    private void argentum$flushBeforeImmediateText(String text, float x, float y, int color, boolean shadow,
            CallbackInfoReturnable<Integer> cir) {
        if (shadow && this.argentum$shadowPending) {
            this.argentum$shadowColor = (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
        }
        if (this.argentum$batcher.shouldFlushBeforeImmediate(text)) {
            this.argentum$batcher.runBeforeImmediateText();
        }
    }

    @Inject(method = "drawLayer(Ljava/lang/String;Z)V", at = @At("HEAD"), cancellable = true)
    private void argentum$beginLayer(String text, boolean shadow, CallbackInfo ci) {
        if (shadow && this.argentum$shadowPending && this.argentum$drawShadowedLayer(text)) {
            ci.cancel();
            return;
        }
        if (!shadow && this.argentum$skipMainLayer) {
            this.argentum$skipMainLayer = false;
            this.argentum$advanceShadowed();
            GlStateManager.color4f(this.argentum$shadowEndRed, this.argentum$shadowEndGreen, this.argentum$shadowEndBlue, this.a);
            this.argentum$batcher.setColor(this.argentum$shadowEndRed, this.argentum$shadowEndGreen, this.argentum$shadowEndBlue, this.a);
            ci.cancel();
            return;
        }

        float advance = this.argentum$batcher.begin(text, shadow, this.argentum$style(), this.x, this.y, this.textureManager,
                this.colors, this.unicode);
        if (!Float.isNaN(advance)) {
            this.x += advance;
            this.argentum$setStyle(this.argentum$batcher.endStyle());
            if (this.argentum$batcher.endColor() != -1) this.color = this.argentum$batcher.endColor();
            ci.cancel();
        }
    }

    @Unique
    private int argentum$style() {
        return (this.obfuscated ? TextBatcher.OBFUSCATED : 0)
                | (this.bold ? TextBatcher.BOLD : 0)
                | (this.strikethrough ? TextBatcher.STRIKETHROUGH : 0)
                | (this.underlined ? TextBatcher.UNDERLINED : 0)
                | (this.italic ? TextBatcher.ITALIC : 0);
    }

    @Unique
    private void argentum$setStyle(int style) {
        this.obfuscated = (style & TextBatcher.OBFUSCATED) != 0;
        this.bold = (style & TextBatcher.BOLD) != 0;
        this.strikethrough = (style & TextBatcher.STRIKETHROUGH) != 0;
        this.underlined = (style & TextBatcher.UNDERLINED) != 0;
        this.italic = (style & TextBatcher.ITALIC) != 0;
    }

    @WrapWithCondition(method = "drawLayer(Ljava/lang/String;FFIZ)I", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;color4f(FFFF)V"))
    private boolean argentum$captureColor(float red, float green, float blue, float alpha) {
        this.argentum$batcher.setColor(red, green, blue, alpha);
        return true;
    }

    @Override
    public Identifier argentum$getFontLocation() {
        return this.fontLocation;
    }

    @Shadow
    protected abstract String bidirectionalShaping(String text);

    @Override
    public String argentum$shapeBidirectional(String text) {
        return this.bidirectionalShaping(text);
    }

    @Override
    public void argentum$invalidateTextCache() {
        this.argentum$batcher.invalidateGeometry();
    }

    @Override
    public void argentum$beginBatch(Runnable beforeImmediateText) {
        this.argentum$batcher.beginElementBatch(beforeImmediateText);
    }

    @Override
    public void argentum$endBatch() {
        this.argentum$batcher.endElementBatch(this.textureManager);
    }
}
