package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;
/**
 * 围猎：远处压低身子摸过去，进到近处散开从各自的方向围上去，够得着就出招，打完退回圈上再来。
 * 出招期间不走动，由招式自己挪身。
 */
final class BeastHuntGoal extends Goal {
    private static final double STALK_FROM = 9;
    private static final double RING = 3.8;
    private static final double STALK_SPEED = 0.35;
    private static final double RUN_SPEED = 1.15;
    /** 摸太久对方也该发现了，改成直接冲。 */
    private static final int STALK_TICKS = 100;
    private static final int THINK_TICKS = 5;
    private static final int FIRE_CHECK_TICKS = 20;
    /** 被火逼退以后多久不再打主意。 */
    private static final int COWED_TICKS = 200;
    private static final int BOLT_RANGE = 16;
    private static final int BOLT_HEIGHT = 7;
    private static final double BOLT_UNTIL = 14;
    private static final float TURN = 30;
    /** 每只兽按编号占圈上的一个方向，黄金角错开就不会挤在一起。 */
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

    private final WildBeast beast;
    private int stalked;

    BeastHuntGoal(WildBeast beast) {
        this.beast = beast;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = beast.getTarget();
        return target != null && target.isAlive() && !beast.cowed();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        stalked = 0;
        beast.setAggressive(true);
    }

    @Override
    public void stop() {
        beast.setAggressive(false);
        beast.setStalking(false);
        beast.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity target = beast.getTarget();
        if (target == null) {
            return;
        }
        if (beast.tickCount % FIRE_CHECK_TICKS == 0 && FireFear.nearFire(target)) {
            beast.cow(COWED_TICKS);
            beast.setTarget(null);
            return;
        }
        if (beast.busy()) {
            beast.getNavigation().stop();
            return;
        }
        beast.getLookControl().setLookAt(target, TURN, TURN);
        double distance = beast.distanceTo(target);
        boolean clear = beast.hasLineOfSight(target);
        if ((beast.tickCount + beast.getId()) % THINK_TICKS != 0) {
            return;
        }
        var moves = beast.wantedMoves(target, distance, clear);
        if (!moves.isEmpty()) {
            face(beast, target, moves.getFirst());
            if (BeastCasts.tryCast(beast, target, moves).isPresent()) {
                beast.getNavigation().stop();
                return;
            }
        }
        if (beast.species().grazes()) {
            bolt(target, distance);
            return;
        }
        boolean stalking = distance > STALK_FROM && clear && stalked < STALK_TICKS
                && beast.getLastHurtByMob() != target;
        beast.setStalking(stalking);
        if (stalking) {
            stalked += THINK_TICKS;
            beast.getNavigation().moveTo(target, STALK_SPEED);
            return;
        }
        double angle = beast.getId() * GOLDEN_ANGLE;
        Vec3 spot = target.position().add(Mth.cos((float) angle) * RING, 0, Mth.sin((float) angle) * RING);
        if (distance > STALK_FROM || !clear || !beast.getNavigation().moveTo(spot.x, spot.y, spot.z, RUN_SPEED)) {
            beast.getNavigation().moveTo(target, RUN_SPEED);
        }
    }

    /** 吃草的兽不追人：够不着就跑开，跑远了便算了。 */
    private void bolt(LivingEntity target, double distance) {
        if (distance > BOLT_UNTIL) {
            beast.setTarget(null);
            return;
        }
        if (beast.getNavigation().isDone()) {
            Vec3 away = DefaultRandomPos.getPosAway(beast, BOLT_RANGE, BOLT_HEIGHT, target.position());
            if (away != null) {
                beast.getNavigation().moveTo(away.x, away.y, away.z, RUN_SPEED);
            }
        }
    }

    /** 打击照身体和视线的朝向量：起手那一刻要正对着，往身后打的招要正背着。 */
    static void face(WildBeast beast, LivingEntity target, String technique) {
        beast.lookAt(target, 360, 360);
        if (beast.strikesBehind(technique)) {
            beast.setYRot(Mth.wrapDegrees(beast.getYRot() + 180));
            beast.setXRot(0);
        }
        beast.setYBodyRot(beast.getYRot());
        beast.setYHeadRot(beast.getYRot());
    }
}
