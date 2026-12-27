package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

/** 站在地上没事时做自己那几样：探食、刺鱼、晾翅、亮羽、起舞；护食的见人走近就罩住翅膀瞪人。 */
final class BirdHabitGoal extends Goal {
    private static final int WHIM = 260;
    /** 起舞、亮羽、晾翅比探食少见。 */
    private static final int RARE = 3;
    private static final int WATER_REACH = 3;
    /** 近到这里才罩翅膀；再近它就飞走了。 */
    private static final double GUARD_RANGE = 12;
    private static final int GUARD_REST_TICKS = 160;
    /** 一只起舞，这么近的同类跟着跳。 */
    private static final double DANCE_RANGE = 8;
    private static final int LONGEST_LAG = 12;

    private final Bird bird;
    private BeastAct chosen = BeastAct.NONE;
    private int guardedAt = -GUARD_REST_TICKS;

    BirdHabitGoal(Bird bird) {
        this.bird = bird;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (bird.winged() || bird.takingOff() || !bird.onGround() || bird.busy() || bird.alarmed()
                || bird.getTarget() != null) {
            return false;
        }
        if (BeastAct.MANTLE.knownTo(bird.species()) && bird.tickCount - guardedAt >= GUARD_REST_TICKS) {
            Player near = bird.level().getNearestPlayer(bird.getX(), bird.getY(), bird.getZ(), GUARD_RANGE,
                    EntitySelector.NO_CREATIVE_OR_SPECTATOR);
            if (near != null) {
                bird.lookAt(near, 360, 0);
                bird.setYBodyRot(bird.getYRot());
                guardedAt = bird.tickCount;
                chosen = BeastAct.MANTLE;
                return true;
            }
        }
        if (bird.getRandom().nextInt(reducedTickDelay(WHIM)) != 0) {
            return false;
        }
        var open = new ArrayList<BeastAct>();
        for (BeastAct act : List.of(BeastAct.FORAGE, BeastAct.FISH, BeastAct.DRY, BeastAct.DISPLAY, BeastAct.DANCE)) {
            boolean common = act == BeastAct.FORAGE || act == BeastAct.FISH;
            if (act.knownTo(bird.species()) && suits(act) && (common || bird.getRandom().nextInt(RARE) == 0)) {
                open.add(act);
            }
        }
        if (open.isEmpty()) {
            return false;
        }
        chosen = open.get(bird.getRandom().nextInt(open.size()));
        return true;
    }

    /** 刺鱼要在水边；晾翅、亮羽、起舞在白天，下雨不晾。 */
    private boolean suits(BeastAct act) {
        return switch (act) {
            case FISH -> byWater();
            case DRY -> !bird.level().isDarkOutside() && !bird.level().isRainingAt(bird.blockPosition());
            case DISPLAY, DANCE -> !bird.level().isDarkOutside();
            default -> true;
        };
    }

    private boolean byWater() {
        BlockPos feet = bird.blockPosition();
        return BlockPos.betweenClosedStream(feet.offset(-WATER_REACH, -1, -WATER_REACH),
                feet.offset(WATER_REACH, 0, WATER_REACH))
                .anyMatch(spot -> bird.level().getFluidState(spot).is(FluidTags.WATER));
    }

    @Override
    public void start() {
        perform(chosen);
    }

    /** 做一段；起舞会带动附近的同类。 */
    void perform(BeastAct act) {
        bird.getNavigation().stop();
        bird.act(act);
        if (act == BeastAct.DANCE) {
            bird.level().getEntitiesOfClass(Bird.class, bird.getBoundingBox().inflate(DANCE_RANGE),
                    other -> other != bird && other.species() == bird.species())
                    .forEach(other -> other.joinDance(bird.getRandom().nextInt(2, LONGEST_LAG)));
        }
    }

    @Override
    public boolean canContinueToUse() {
        return bird.act() == chosen && !bird.alarmed();
    }

    @Override
    public void stop() {
        // 受惊了就不把这一段做完；挨打已经换成受击的不去动它。
        if (bird.act() == chosen) {
            bird.act(BeastAct.NONE);
        }
    }
}
