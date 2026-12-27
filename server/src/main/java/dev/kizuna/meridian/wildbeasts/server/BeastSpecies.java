package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild.Muscle;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartTracks;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 一种野兽：底子、三档的年岁、个头、走跑和会的招。山狼写在这里；其余各种由导入脚本从数据包生成
 * {@code /meridian_wild_beasts/beasts/<id>.txt}，由 {@link BeastFile} 读。数值都是初值。
 *
 * @param kin 招式、掉落、叫声用哪一种的；各种马都用 horse 的，其余写自己
 * @param company 自然出来时带着哪些别的种，各几只
 * @param egg 有没有刷怪蛋。图标还没画的先没有，只能用命令放
 * @param mount 骑得的才有
 * @param clips 用哪一种的剪辑。同一种兽的高境界变体和原来那种共用一套动作（白额虎王用虎的），其余都是自己的 ID
 * @param own 这几个动作不和同类共用，剪辑叫 {@code <自己的 ID>_<act>}：体形差得多，照共用的那份腿会穿进身子
 */
public record BeastSpecies(String id, BeastBuild build, Years unopened, Years wandering, Years trueQi,
                           Shape shape, Temper temper, Map<String, Double> gaits, List<Move> moves,
                           List<String> models, Herd herd, String kin, List<Company> company, boolean egg,
                           Optional<Mount> mount, String clips, Set<String> own, PartTracks tracks) {
    public static final BeastSpecies MOUNTAIN_WOLF = wolf();
    private static final List<BeastSpecies> ALL = all();
    /** 比这慢算站着，单位格每秒。 */
    public static final double MOVING = 0.15;
    /** 比奔跑还快这么多倍，是被挪过去的，不是走过去的。 */
    private static final double TELEPORTED = 4;
    private static final double OFF_HOURS_SHARE = 1.0 / 3;

    /** 年岁范围，两头都含。 */
    public record Years(double low, double high) { }

    /**
     * 个头，单位格。
     *
     * @param scale 几何画出来要放大多少倍；下面几个数和部位箱都已经乘过
     * @param wanderingSize 通炁那档比凡兽大多少倍
     * @param trueSize 异兽那档比凡兽大多少倍
     * @param neckRoot 转头时头颈绕着转的那一点
     */
    public record Shape(double scale, double width, double height, double eyeHeight, double wanderingSize,
                        double trueSize, Vec neckRoot) {
        public double size(BeastRank rank) {
            return switch (rank) {
                case UNOPENED -> 1;
                case WANDERING -> wanderingSize;
                case TRUE -> trueSize;
            };
        }
    }

    /** 性子和原版属性。{@code hunts} 为真的夜里会主动找人。 */
    public record Temper(boolean hunts, double health, double speed, double bite) { }

    /**
     * 一招什么情形下用。
     *
     * @param act 剪辑后缀，也是功法库里那一式的末段名字：{@code <种>_<act>}
     * @param behind 目标在身后才用
     */
    public record Move(String act, double nearest, double farthest, boolean behind) { }

    /** 自然出来时一次几只，和别的种争同一片地方时占几份。 */
    public record Herd(int least, int most, int weight) { }

    /** 群里跟着的另一种，几只，两头都含。 */
    public record Company(String species, int least, int most) { }

    public BeastSpecies {
        company = List.copyOf(company);
        gaits = Map.copyOf(gaits);
        moves = List.copyOf(moves);
        models = List.copyOf(models);
        own = Set.copyOf(own);
        if (models.size() != BeastRank.values().length) {
            throw new IllegalArgumentException(id + " 要给每一档写上用哪份模型");
        }
    }

    public static List<BeastSpecies> values() {
        return ALL;
    }

    /** 实体类型和身体模板共用这一个 ID。 */
    public String qualifiedId() {
        return WildBeastContent.NAMESPACE + ":" + id;
    }

    /** 这种兽的某个动作是哪段剪辑。 */
    public String clip(String act) {
        return (own.contains(act) ? id : clips) + "_" + act;
    }

    /** 功法库里这个动作的那一式。 */
    public String technique(String act) {
        return WildBeastContent.NAMESPACE + ":" + kin + "_" + act;
    }

    /**
     * 四足照这个步速走着时是哪段步态的剪辑；站着返回空。
     *
     * @param speed 一秒走几格，已经除掉个头
     */
    public Optional<String> stride(double speed, boolean stalking) {
        if (!gaits.containsKey("trot") || speed < MOVING || speed > gaits.get("run") * TELEPORTED) {
            return Optional.empty();
        }
        if (stalking && gaits.containsKey("stalk")) {
            return Optional.of(clip("stalk"));
        }
        // 门槛和画面挑步态的一样，取慢、快两种原速的正中。
        return Optional.of(clip(speed < (gaits.get("walk") + gaits.get("trot")) / 2 ? "walk"
                : speed < (gaits.get("trot") + gaits.get("run")) / 2 ? "trot" : "run"));
    }

    /** 吃草的四足：没有伏行这一步态，闲时低头吃草，不追人。 */
    public boolean grazes() {
        return gaits.containsKey("trot") && !gaits.containsKey("stalk");
    }

    /** 天黑、天亮时各有几成机会出来：夜里主动找食的白天少，别的夜里少。 */
    public double outAndAbout(boolean dark) {
        return dark == temper.hunts() ? 1 : OFF_HOURS_SHARE;
    }

    public Years years(BeastRank rank) {
        return switch (rank) {
            case UNOPENED -> unopened;
            case WANDERING -> wandering;
            case TRUE -> trueQi;
        };
    }

    /** 这一档用哪份几何和贴图；没有分档模型的，三档同一份。 */
    public String model(BeastRank rank) {
        return models.get(rank.ordinal());
    }

    public static Optional<BeastSpecies> of(String qualifiedId) {
        return ALL.stream().filter(species -> species.qualifiedId().equals(qualifiedId)).findFirst();
    }

    private static List<BeastSpecies> all() {
        var all = new ArrayList<BeastSpecies>();
        all.add(MOUNTAIN_WOLF);
        all.addAll(BeastFile.loadAll());
        return List.copyOf(all);
    }

    /** 站定时的部位箱按模型方块的外框算出来；腿箱只到肚皮，上面那截算躯干。 */
    private static BeastSpecies wolf() {
        var boxes = new PartHitboxes(List.of(
                new PartBox("head", new Vec(0.000, 0.953, 0.844), new Vec(0.250, 0.172, 0.281)),
                new PartBox("neck", new Vec(0.000, 0.842, 0.505), new Vec(0.156, 0.232, 0.263)),
                new PartBox("chest", new Vec(0.000, 0.656, 0.219), new Vec(0.219, 0.281, 0.281)),
                new PartBox("rump", new Vec(0.000, 0.656, -0.281), new Vec(0.156, 0.188, 0.281)),
                new PartBox("front_left_leg", new Vec(0.141, 0.188, 0.297), new Vec(0.062, 0.188, 0.109)),
                new PartBox("front_right_leg", new Vec(-0.141, 0.188, 0.297), new Vec(0.062, 0.188, 0.109)),
                new PartBox("hind_left_leg", new Vec(0.141, 0.234, -0.420), new Vec(0.064, 0.234, 0.216)),
                new PartBox("hind_right_leg", new Vec(-0.141, 0.234, -0.420), new Vec(0.064, 0.234, 0.216)),
                new PartBox("tail", new Vec(0.000, 0.553, -0.734), new Vec(0.094, 0.321, 0.287))));
        var build = new QuadrupedBuild(15, 12, 22, 18, 12, 4, 0.25,
                new Muscle(600, 450, 5000), new Muscle(700, 550, 7000), new Muscle(500, 400, 8000),
                new Muscle(500, 400, 8000), new Muscle(40, 20, 600),
                new Muscle(500, 450, 10000), new Muscle(650, 600, 11000), boxes);
        return new BeastSpecies("mountain_wolf", build, new Years(2, 6), new Years(6, 15), new Years(15, 40),
                new Shape(1, 0.8, 0.95, 0.8, 1.1, 1.2, new Vec(0, 0.75, 0.375)), new Temper(true, 16, 0.3, 4),
                Map.of("walk", 0.9, "trot", 2.5, "run", 5.0, "stalk", 0.6),
                List.of() /* 出招看 WolfMoves，要数同伴 */,
                List.of("mountain_wolf", "mountain_wolf_qi", "mountain_wolf_true"),
                new Herd(3, 5, 4), "mountain_wolf", List.of(), true, Optional.empty(), "mountain_wolf", Set.of(),
                PartTracks.load("/meridian_wild_beasts/mountain_wolf_tracks.txt", boxes));
    }
}
