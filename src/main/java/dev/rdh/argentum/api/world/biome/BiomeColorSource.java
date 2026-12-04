package dev.rdh.argentum.api.world.biome;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;

/**
 * A biome tint used in terrain meshing. Colors are blended across nearby biomes and cached per source,
 * so reuse one BCS instance per kind of tint.
 */
public interface BiomeColorSource {
    /** {@return the RGB tint at {@code pos} in {@code biome}} */
    int resolve(Biome biome, BlockPos pos);
}
