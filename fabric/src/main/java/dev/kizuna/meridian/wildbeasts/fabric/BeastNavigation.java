package dev.kizuna.meridian.wildbeasts.fabric;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 地上寻路。身宽满一格的活物，原版让它瞄着路点格子的角走，判到没到却从格子中心量半个身宽：
 * 身宽刚过一格的（马、熊）差几分就不算到，跑快了会绕着路点打圈。这里从它瞄着的那一点量。
 */
final class BeastNavigation extends GroundPathNavigation {
    BeastNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected void followThePath() {
        if (mob.getBbWidth() >= 1) {
            Vec3 off = path.getNextEntityPos(mob).subtract(mob.position());
            double near = mob.getBbWidth() / 2;
            if (Math.abs(off.x) < near && Math.abs(off.z) < near
                    && Math.abs(off.y) < getMaxVerticalDistanceToWaypoint()) {
                path.advance();
                if (path.isDone()) {
                    return;
                }
            }
        }
        super.followThePath();
    }
}
