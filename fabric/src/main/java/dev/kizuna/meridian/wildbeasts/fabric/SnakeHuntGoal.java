package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;

/** 贴着地慢慢摸到猎物跟前，盘好，弹出去咬。 */
final class SnakeHuntGoal extends Goal {
    /** 到这么近就停下来盘；大蛇按够得着的远近放大。 */
    private static final double POISED = 1.3;
    /** 盘着的时候猎物挪开这么远才追。 */
    private static final double CHASE = 2.2;
    private static final double CREEP = 0.8;
    private static final int THINK_TICKS = 5;
    private static final float TURN = 30;

    private final Snake snake;

    SnakeHuntGoal(Snake snake) {
        this.snake = snake;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = snake.getTarget();
        return target != null && target.isAlive() && !snake.fleeing();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        snake.coil(false);
        snake.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity target = snake.getTarget();
        if (target == null || snake.busy()) {
            return;
        }
        snake.getLookControl().setLookAt(target, TURN, TURN);
        if (snake.tickCount % THINK_TICKS != 0) {
            return;
        }
        double distance = snake.distanceTo(target) / snake.stretch();
        if (distance < (snake.coiled() ? CHASE : POISED)) {
            snake.getNavigation().stop();
            snake.strikeAt(target);
        } else {
            snake.coil(false);
            snake.getNavigation().moveTo(target, CREEP);
        }
    }
}
