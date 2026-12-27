package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/** 有人走近就盘起来，转过去对着，隔一阵咝一声；警告过还往前凑，或者打了它，就咬。僵持久了松开，换个地方待。 */
final class SnakeGuardGoal extends Goal {
    /** 走着的人到这么近它就盘起来，格；蹲着走能摸得近些。大蛇按够得着的远近放大。 */
    private static final double NOTICE = 4;
    private static final double NOTICE_SNEAKING = 2;
    /** 退到这么远才算走了。 */
    private static final double RELAX = 5.5;
    private static final int CALM_TICKS = 60;
    private static final int LONGEST = 240;
    private static final int TIRED_TICKS = 200;
    /** 头一声咝完才会咬。 */
    private static final int WARNING_TICKS = 30;
    private static final int HISS_INTERVAL = 60;
    private static final int THINK_TICKS = 5;
    private static final float TURN = 12;
    /** 大蛇身子沉，转得慢，绕得到它背后。 */
    private static final float HEAVY_TURN = 4;

    private final Snake snake;
    private LivingEntity threat;
    private int since;
    private int lastNear;
    private int tiredUntil;

    SnakeGuardGoal(Snake snake) {
        this.snake = snake;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** 盘累了，正想溜。 */
    boolean tired() {
        return snake.tickCount < tiredUntil;
    }

    @Override
    public boolean canUse() {
        if (snake.fleeing()) {
            return false;
        }
        LivingEntity attacker = snake.getLastHurtByMob();
        if (near(attacker, RELAX * snake.stretch())) {
            threat = attacker;
            return true;
        }
        if (tired()) {
            return false;
        }
        double stretch = snake.stretch();
        Player player = snake.level().getNearestPlayer(snake.getX(), snake.getY(), snake.getZ(), NOTICE * stretch,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR);
        if (player == null || !near(player, (player.isCrouching() ? NOTICE_SNEAKING : NOTICE) * stretch)
                || !snake.hasLineOfSight(player)) {
            return false;
        }
        threat = player;
        return true;
    }

    private boolean near(LivingEntity other, double distance) {
        return other != null && other.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(other)
                && snake.distanceToSqr(other) < distance * distance;
    }

    @Override
    public boolean canContinueToUse() {
        return threat.isAlive() && !snake.fleeing() && snake.tickCount - lastNear < CALM_TICKS
                && (snake.tickCount - since < LONGEST || provoked());
    }

    private boolean provoked() {
        return snake.getLastHurtByMob() == threat;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        since = snake.tickCount;
        lastNear = since;
        snake.getNavigation().stop();
        snake.setAggressive(true);
        snake.coil(true);
    }

    @Override
    public void stop() {
        if (snake.tickCount - since >= LONGEST) {
            tiredUntil = snake.tickCount + TIRED_TICKS;
        }
        snake.setAggressive(false);
        snake.coil(false);
        threat = null;
    }

    @Override
    public void tick() {
        if (near(threat, RELAX * snake.stretch())) {
            lastNear = snake.tickCount;
        }
        if (snake.busy()) {
            return;
        }
        float turn = snake.giant() ? HEAVY_TURN : TURN;
        snake.getLookControl().setLookAt(threat, turn, turn);
        double toward = Mth.atan2(threat.getZ() - snake.getZ(), threat.getX() - snake.getX()) * Mth.RAD_TO_DEG - 90;
        snake.setYRot(Mth.approachDegrees(snake.getYRot(), (float) toward, turn));
        snake.setYBodyRot(snake.getYRot());
        int spent = snake.tickCount - since;
        if (spent % THINK_TICKS == 0 && (spent > WARNING_TICKS || provoked()) && snake.strikeAt(threat)) {
            return;
        }
        if (spent % HISS_INTERVAL == THINK_TICKS + 1) {
            snake.hiss();
        }
    }
}
