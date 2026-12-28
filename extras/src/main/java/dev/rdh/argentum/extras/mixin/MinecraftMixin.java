package dev.rdh.argentum.extras.mixin;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Shadow
    public int width;

    @Shadow
    public int height;

    // The game draws its loading screen at the size it asked for, but a high-DPI window has more pixels than that.
    @Inject(method = "initDisplay", at = @At("RETURN"))
    private void argentumExtras$useDisplaySize(CallbackInfo ci) {
        this.width = Display.getWidth();
        this.height = Display.getHeight();
    }
}
