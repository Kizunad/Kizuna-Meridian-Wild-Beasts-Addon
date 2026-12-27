package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.Locale;

/** 鸟此刻怎么待在空里；地上的站和走按步速挑。 */
public enum BirdMotion {
    GROUND, FLAP, SOAR, STOOP,
    /** 翅膀伤重或死在半空，直往下掉。 */
    FALL;

    String clip(BeastSpecies species) {
        return species.clip(this == GROUND ? "perch" : name().toLowerCase(Locale.ROOT));
    }

    /** 靠翅膀撑着，不受重力。 */
    boolean winged() {
        return this == FLAP || this == SOAR || this == STOOP;
    }
}
