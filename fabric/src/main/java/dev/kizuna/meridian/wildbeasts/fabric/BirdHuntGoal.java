package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/** 从高处扑下来抓一把就拉起，绕开再来一回。翅膀废了就站在地上啄。 */
final class BirdHuntGoal extends Goal {
    /** 离开猎物这么远才回头俯冲，格。 */
    private static final double STANDOFF = 9;
    private static final int LONGEST_CLIMB = 120;
    private static final int LONGEST_STOOP = 60;
    /** 起手到爪子抓实的时长，和招式目录里的一样。 */
    private static final double CONTACT_SECONDS = 0.36;
    /** 爪子在身前下方，身子停在猎物上面一点。 */
    private static final double OVER = 0.15;
    private static final int THINK_TICKS = 5;
    private static final double WALK = 1;
    private static final float TURN = 30;

    private enum Phase { CLIMB, STOOP, STRIKE }

    private final Bird bird;
    private Phase phase = Phase.CLIMB;
    private int since;
    private Vec3 perch = Vec3.ZERO;

    BirdHuntGoal(Bird bird) {
        this.bird = bird;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = bird.getTarget();
        return target != null && target.isAlive() && !bird.fleeing();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        bird.setAggressive(true);
        climb();
    }

    @Override
    public void stop() {
        bird.setAggressive(false);
        bird.getNavigation().stop();
    }

    private void enter(Phase next) {
        phase = next;
        since = bird.tickCount;
    }

    /** 接着往前飞，飞出去再兜回来。 */
    private void climb() {
        enter(Phase.CLIMB);
        LivingEntity target = bird.getTarget();
        if (target != null) {
            Vec3 ahead = bird.getForward().horizontal().normalize();
            perch = target.position().add(ahead.scale(STANDOFF)).add(0, bird.flight().height() * 0.7, 0);
        }
    }

    @Override
    public void tick() {
        LivingEntity target = bird.getTarget();
        if (target == null || bird.takingOff()) {
            return;
        }
        if (FireFear.nearFire(target)) {
            bird.setTarget(null);
            return;
        }
        if (bird.winged()) {
            aloft(target);
        } else if (!bird.busy()) {
            onFoot(target);
        }
    }

    private void onFoot(LivingEntity target) {
        double distance = bird.distanceTo(target);
        bird.getLookControl().setLookAt(target, TURN, TURN);
        if (bird.tickCount % THINK_TICKS != 0 || strike(target, distance)) {
            return;
        }
        if (bird.canFly()) {
            bird.takeOff();
            climb();
        } else {
            bird.getNavigation().moveTo(target, WALK);
        }
    }

    private void aloft(LivingEntity target) {
        int spent = bird.tickCount - since;
        double fast = bird.flight().stoop();
        Vec3 aim = target.position().add(0, target.getBbHeight() * 0.6 + OVER, 0);
        switch (phase) {
            case CLIMB -> {
                bird.flyTo(perch, bird.flight().cruise(), false);
                if (bird.position().distanceTo(perch) < 2.5 || spent > LONGEST_CLIMB) {
                    enter(Phase.STOOP);
                }
            }
            case STOOP -> {
                bird.flyTo(aim, fast, true);
                double gap = bird.position().distanceTo(aim);
                // 照现在的速度，抓实那一刻正好到跟前。
                if (gap < Math.max(1.5, bird.getDeltaMovement().length() * 20 * CONTACT_SECONDS)
                        && strike(target, gap)) {
                    enter(Phase.STRIKE);
                } else if (spent > LONGEST_STOOP) {
                    climb();
                }
            }
            case STRIKE -> {
                double left = CONTACT_SECONDS - spent / 20.0;
                if (left > 0 && bird.act() == BeastAct.STRIKE) {
                    bird.flyTo(aim, Math.min(fast, bird.position().distanceTo(aim) / Math.max(left, 0.05)), true);
                } else {
                    climb();
                }
            }
        }
    }

    private boolean strike(LivingEntity target, double distance) {
        List<String> moves = bird.wantedMoves(target, distance, bird.hasLineOfSight(target));
        if (moves.isEmpty()) {
            return false;
        }
        // 打击照身体和视线的朝向量，起手那一刻要正对着。
        bird.lookAt(target, 360, 360);
        bird.setYBodyRot(bird.getYRot());
        bird.setYHeadRot(bird.getYRot());
        return BeastCasts.tryCast(bird, target, moves).isPresent();
    }
}
