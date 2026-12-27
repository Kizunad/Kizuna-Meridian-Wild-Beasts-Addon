package dev.kizuna.meridian.wildbeasts.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/** 野兽怕火：点着的火把、营火、明火周围不敢靠近。 */
final class FireFear {
    static final int RADIUS = 8;
    private static final int HEIGHT = 3;

    private FireFear() { }

    static boolean nearFire(Level level, BlockPos center) {
        for (BlockPos pos : BlockPos.withinManhattan(center, RADIUS, HEIGHT, RADIUS)) {
            if (pos.distSqr(center) <= RADIUS * RADIUS && level.isLoaded(pos) && burning(level.getBlockState(pos))) {
                return true;
            }
        }
        return false;
    }

    static boolean nearFire(Entity entity) {
        return nearFire(entity.level(), entity.blockPosition());
    }

    private static boolean burning(BlockState state) {
        return state.getBlock() instanceof BaseTorchBlock || state.is(BlockTags.FIRE)
                || state.is(BlockTags.CAMPFIRES) && state.getValue(CampfireBlock.LIT);
    }
}
