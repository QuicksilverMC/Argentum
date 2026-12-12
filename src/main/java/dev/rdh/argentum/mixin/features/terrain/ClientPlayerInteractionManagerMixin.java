package dev.rdh.argentum.mixin.features.terrain;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.rdh.argentum.impl.render.terrain.ArgentumWorldRenderer;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.function.BooleanSupplier;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @WrapMethod(method = "finishMiningBlock")
    private boolean argentum$rebuildBrokenBlock(BlockPos pos, Direction face, Operation<Boolean> original) {
        return argentum$playerEdit(() -> original.call(pos, face));
    }

    @WrapMethod(method = "useBlock")
    private boolean argentum$rebuildUsedBlock(LocalClientPlayerEntity player, ClientWorld world, ItemStack itemInHand, BlockPos pos, Direction face, Vec3d facePos, Operation<Boolean> original) {
        return argentum$playerEdit(() -> original.call(player, world, itemInHand, pos, face, facePos));
    }

    @Unique
    private static boolean argentum$playerEdit(BooleanSupplier action) {
        var renderer = ArgentumWorldRenderer.instanceNullable();
        if (renderer == null) return action.getAsBoolean();

        renderer.setPlayerEdit(true);
        try {
            return action.getAsBoolean();
        } finally {
            renderer.setPlayerEdit(false);
        }
    }
}
