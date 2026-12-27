package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;

/** 野兽的一次性动作。服务端定哪一刻做哪个，两端照同一份剪辑算画面和部位箱。 */
public enum BeastAct {
    NONE(false),
    POUNCE(true),
    REND(true),
    HOWL(true),
    SWIPE(true),
    HEAVE(true),
    SLAM(true),
    /** 马和驴：前面有人就扬前蹄，后面有人就尥蹶子。 */
    REAR(true),
    KICK(true),
    TAIL(true),
    ROAR(true),
    /** 鸟从空里扑下来抓；蛇弹出去咬。 */
    STRIKE(true),
    PECK(true),
    CALL(false),
    /** 站着时隔一阵来一段：山狼嗅地，虎打哈欠；吃草的换成低头吃草。 */
    SNIFF(false),
    GRAZE(false),
    /** 不攻击的鸟探地找食；剪辑和猛禽撕啄同一个后缀，不算出招。 */
    FORAGE("peck", false),
    FISH(false),
    /** 张着翅膀晾。 */
    DRY(false),
    /** 雄鸟亮羽。 */
    DISPLAY(false),
    DANCE(false),
    /** 罩住翅膀护食。 */
    MANTLE(false),
    HISS(false),
    TAKEOFF(false),
    LAND(false),
    HURT_LEFT("hurt_l", false),
    HURT_RIGHT("hurt_r", false),
    AIR_HURT_LEFT("air_hurt_l", false),
    AIR_HURT_RIGHT("air_hurt_r", false),
    DEATH(true);

    private static final double TICKS_PER_SECOND = 20;

    private final String suffix;
    /** 正在做的时候挨打不改做受击。 */
    private final boolean steady;

    BeastAct(boolean steady) {
        this.suffix = name().toLowerCase(java.util.Locale.ROOT);
        this.steady = steady;
    }

    BeastAct(String suffix, boolean steady) {
        this.suffix = suffix;
        this.steady = steady;
    }

    public String clip(BeastSpecies species) {
        return species.clip(suffix);
    }

    public double seconds(BeastSpecies species) {
        return species.tracks().seconds(clip(species));
    }

    /** 开始了 ticks 刻以后还在不在做；倒下的不会自己起来。 */
    public boolean running(BeastSpecies species, double ticks) {
        return this == DEATH || this != NONE && ticks < seconds(species) * TICKS_PER_SECOND;
    }

    /** 功法库的一式对应哪个动作：山狼三式直接叫动作名，别的兽写成「种_动作」。 */
    static BeastAct of(BeastSpecies species, String technique) {
        String name = technique.substring(technique.indexOf(':') + 1);
        String suffix = name.startsWith(species.kin() + "_") ? name.substring(species.kin().length() + 1) : name;
        for (BeastAct act : values()) {
            if (act.steady && act != DEATH && act.suffix.equals(suffix)) {
                return act;
            }
        }
        return NONE;
    }

    /** 这种兽有没有这个动作的剪辑。 */
    public boolean knownTo(BeastSpecies species) {
        return this != NONE && species.tracks().has(clip(species));
    }

    /** 是不是出招（受击、收势、倒下都不算）。 */
    boolean strike() {
        return steady && this != DEATH;
    }

    /** 闲着才做的，要走、要打随时丢下。 */
    boolean idle() {
        return this == SNIFF || this == GRAZE;
    }

    boolean steady() {
        return steady;
    }
}
