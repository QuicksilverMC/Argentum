package dev.rdh.argentum.mixin.features.terrain;

import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.MovingBlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(MovingBlockEntity.class)
public abstract class MovingBlockEntityMixin extends BlockEntity {
    @Shadow
    private Direction facing;

    @Shadow
    private boolean extending;

    @Override
    public void cancelRemoval() {
        super.cancelRemoval();
        this.argentum$rebuildSection(this.pos);
        // the block leaves this position, which can be in another section
        this.argentum$rebuildSection(this.pos.offset(this.extending ? this.facing.getOpposite() : this.facing));
    }

    @Override
    public void markRemoved() {
        super.markRemoved();
        this.argentum$rebuildSection(this.pos);
    }

    @Unique
    private void argentum$rebuildSection(BlockPos pos) {
        if (this.world == null || !this.world.isClient) return;
        var renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer != null) renderer.onMovingBlockChanged(pos);
    }
}
