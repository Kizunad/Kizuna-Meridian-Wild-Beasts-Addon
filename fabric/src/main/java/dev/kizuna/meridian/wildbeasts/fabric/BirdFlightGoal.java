package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** 飞起来盘旋一阵再落下。隔一阵自己起兴，有人走近或伤重时马上飞走，换个地方落。 */
final class BirdFlightGoal extends Goal {
    private static final double SHY_RANGE = 7;
    private static final int WHIM = 700;
    private static final int SHORTEST = 200;
    private static final int LONGEST = 700;
    private static final double CIRCLE = 11;
    /** 吓飞以后圆心挪开这么远。 */
    private static final double ESCAPE = 26;
    /** 离落点这么高时放慢、收身。 */
    private static final double FLARE = 1.3;
    private static final int LANDING_TICKS = 400;
    private static final int SITES = 10;

    private final Bird bird;
    private Vec3 center = Vec3.ZERO;
    private int until;
    private Vec3 site;

    BirdFlightGoal(Bird bird) {
        this.bird = bird;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (bird.winged()) {
            return true;
        }
        if (!bird.canFly() || !bird.onGround() || bird.busy() && !bird.alarmed()) {
            return false;
        }
        Player near = shy();
        if (near == null && !bird.fleeing() && !bird.alarmed()
                && (bird.level().isDarkOutside() || bird.getRandom().nextInt(reducedTickDelay(WHIM)) != 0)) {
            return false;
        }
        LivingEntity threat = near != null ? near : bird.alarmed() ? bird.getLastHurtByMob() : null;
        Vec3 away = threat == null ? Vec3.ZERO
                : bird.position().subtract(threat.position()).horizontal().normalize();
        center = bird.position().add(away.scale(ESCAPE));
        return true;
    }

    private Player shy() {
        return bird.level().getNearestPlayer(bird.getX(), bird.getY(), bird.getZ(), SHY_RANGE,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR);
    }

    @Override
    public boolean canContinueToUse() {
        return bird.canFly() && (bird.takingOff() || bird.winged());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        site = null;
        until = bird.tickCount + bird.getRandom().nextInt(SHORTEST, LONGEST);
        if (bird.winged()) {
            center = bird.position();
        } else {
            bird.takeOff();
        }
    }

    @Override
    public void tick() {
        if (!bird.winged()) {
            return;
        }
        if (site == null && bird.tickCount > until) {
            site = landing();
            if (site == null) {
                // 底下是水或岩浆：往别处挪一段再找。
                center = center.add(bird.getForward().horizontal().scale(ESCAPE));
                until = bird.tickCount + SHORTEST / 2;
            }
        }
        if (site != null) {
            land();
            return;
        }
        double angle = bird.tickCount * bird.flight().cruise() / 20 / CIRCLE + bird.getId();
        double ground = bird.level().getHeight(Heightmap.Types.MOTION_BLOCKING, bird.getBlockX(), bird.getBlockZ());
        bird.flyTo(new Vec3(center.x + Mth.cos((float) angle) * CIRCLE, ground + bird.flight().height(),
                center.z + Mth.sin((float) angle) * CIRCLE), bird.flight().cruise(), false);
    }

    private void land() {
        double above = bird.getY() - site.y;
        if (bird.onGround()) {
            bird.touchDown();
            return;
        }
        if (bird.tickCount > until + LANDING_TICKS) {
            site = null;
            until = bird.tickCount + SHORTEST / 2;
            return;
        }
        double flat = site.subtract(bird.position()).horizontalDistance();
        if (flat < 1 && above < FLARE && bird.act() != BeastAct.LAND) {
            bird.act(BeastAct.LAND);
        }
        // 先在落点上方对准，再往下沉。
        double height = flat < 1 ? -0.3 : Math.min(above, FLARE + flat * 0.45);
        double speed = Math.min(bird.flight().cruise(), 1.8 + flat * 0.8 + Math.max(0, above - FLARE) * 0.6);
        bird.flyTo(site.add(0, height, 0), speed, false);
    }

    private Vec3 landing() {
        for (int i = 0; i < SITES; i++) {
            double angle = bird.getRandom().nextDouble() * Math.TAU;
            BlockPos column = BlockPos.containing(center.x + Math.cos(angle) * CIRCLE, 0,
                    center.z + Math.sin(angle) * CIRCLE);
            if (!bird.level().isLoaded(column)) {
                continue;
            }
            // 树冠也能落。
            BlockPos spot = bird.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
            if (bird.level().getFluidState(spot.below()).isEmpty() && !FireFear.nearFire(bird.level(), spot)) {
                return Vec3.atBottomCenterOf(spot);
            }
        }
        return null;
    }
}
