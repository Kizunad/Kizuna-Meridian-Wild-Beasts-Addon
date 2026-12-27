package dev.kizuna.meridian.wildbeasts.fabric.client;

import dev.kizuna.meridian.wildbeasts.fabric.Steed;
import dev.kizuna.meridian.wildbeasts.server.AvianBuild;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.Locale;

/** 按实际步速挑站、走、小跑、奔，再把剪辑快慢对到步速上，脚不打滑。各种兽原速多快写在物种数据里，单位格每秒。 */
enum Gait {
    STAND("idle"), WALK, TROT, RUN,
    /** 低伏逼近，由服务端说了算，不按步速挑。 */
    STALK;

    /** 换步态的门槛留一段回差，速度在边上晃时不来回切。 */
    private static final double HYSTERESIS = 0.25;
    private static final double SLOWEST = 0.4;
    private static final double FASTEST = 2;
    private static final double RATE_STEP = 0.05;

    private final String suffix;

    Gait() {
        this.suffix = name().toLowerCase(Locale.ROOT);
    }

    Gait(String suffix) {
        this.suffix = suffix;
    }

    String clip(BeastSpecies species) {
        if (this == STAND && species.build() instanceof AvianBuild) {
            return species.clip("perch");
        }
        return species.clip(suffix);
    }

    /** 有人骑着时按骑手要的那一档来，不按步速猜：快走和慢小跑一样快，看着不能来回变。 */
    static Gait ridden(Steed.Pace pace, double speed) {
        if (speed < BeastSpecies.MOVING) {
            return STAND;
        }
        return switch (pace) {
            case WALK -> WALK;
            case TROT -> TROT;
            case RUN -> RUN;
        };
    }

    static Gait of(BeastSpecies species, double speed, Gait current, boolean stalking) {
        if (stalking) {
            return STALK;
        }
        return of(species, speed, current == STALK ? WALK : current);
    }

    private static Gait of(BeastSpecies species, double speed, Gait current) {
        if (speed < BeastSpecies.MOVING) {
            return STAND;
        }
        if (!species.gaits().containsKey(TROT.suffix)) {
            // 鸟在地上只会走，蛇只会游。
            return WALK;
        }
        return pick(species, speed, WALK, TROT, current) ? WALK
                : pick(species, speed, TROT, RUN, current) ? TROT : RUN;
    }

    /** 门槛取慢、快两种步态原速的正中。 */
    private static boolean pick(BeastSpecies species, double speed, Gait gait, Gait faster, Gait current) {
        double limit = (gait.speed(species) + faster.speed(species)) / 2;
        return speed < (current.ordinal() <= gait.ordinal() ? limit + HYSTERESIS : limit - HYSTERESIS);
    }

    private double speed(BeastSpecies species) {
        return species.gaits().get(suffix);
    }

    /** 按 0.05 一档取整：匀速走时不必每 tick 都交新状态。 */
    float rate(BeastSpecies species, double actual) {
        if (this == STAND) {
            return 1;
        }
        double rate = Math.clamp(actual / speed(species), SLOWEST, FASTEST);
        return (float) (Math.round(rate / RATE_STEP) * RATE_STEP);
    }
}
