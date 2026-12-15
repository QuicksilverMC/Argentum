package dev.rdh.argentum.impl.ext;

import net.minecraft.client.Minecraft;
import net.minecraft.resource.Identifier;

public interface HttpTextureExtension {
    default int[] argentum$getHeadPixels() {
        return null;
    }

    default boolean argentum$hasTranslucency() {
        return false;
    }

    static boolean hasTranslucency(Identifier texture) {
        return Minecraft.getInstance().getTextureManager().get(texture) instanceof HttpTextureExtension ext && ext.argentum$hasTranslucency();
    }
}
