package dev.rdh.argentum.mixin.features.terrain;

import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MovingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MovingBlockEntity.class)
public abstract class MovingBlockEntityMixin extends BlockEntity {
    @Override
    public void cancelRemoval() {
        super.cancelRemoval();
        this.argentum$rebuildSection();
    }

    @Override
    public void markRemoved() {
        super.markRemoved();
        this.argentum$rebuildSection();
    }

    @Unique
    private void argentum$rebuildSection() {
        if (this.world == null || !this.world.isClient) return;
        var renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer != null) renderer.onMovingBlockChanged(this.pos);
    }
}
