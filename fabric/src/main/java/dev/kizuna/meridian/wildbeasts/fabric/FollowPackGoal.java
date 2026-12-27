package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/** 闲着的时候不离头狼太远。 */
final class FollowPackGoal extends Goal {
    private static final double STRAY = 12;
    private static final double CLOSE = 5;
    private static final double LOST = 48;
    private static final double SPEED = 0.9;
    private static final int REPATH_TICKS = 20;

    private final MountainWolf wolf;
    private LivingEntity leader;

    FollowPackGoal(MountainWolf wolf) {
        this.wolf = wolf;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (wolf.pack() == null || wolf.getTarget() != null || wolf.busy() || wolf.cowed()
                || !(wolf.level() instanceof ServerLevel level)
                || !(level.getEntity(wolf.pack().leader()) instanceof LivingEntity found) || found == wolf) {
            return false;
        }
        leader = found;
        double distance = wolf.distanceTo(leader);
        return leader.isAlive() && distance > STRAY && distance < LOST;
    }

    @Override
    public boolean canContinueToUse() {
        return leader.isAlive() && wolf.getTarget() == null && !wolf.cowed() && wolf.distanceTo(leader) > CLOSE
                && wolf.distanceTo(leader) < LOST;
    }

    @Override
    public void start() {
        wolf.getNavigation().moveTo(leader, SPEED);
    }

    @Override
    public void tick() {
        if (wolf.tickCount % REPATH_TICKS == 0) {
            wolf.getNavigation().moveTo(leader, SPEED);
        }
    }

    @Override
    public void stop() {
        wolf.getNavigation().stop();
    }
}
