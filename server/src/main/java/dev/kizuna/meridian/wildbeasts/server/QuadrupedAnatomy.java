package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.protocol.pb.BodyMessages.*;
import java.util.List;

/**
 * 四足野兽的构型：9 个部位、27 块组织、4 个器官、8 条经脉。各种类只在 {@link QuadrupedBuild} 里给数，部位和经脉的 ID 共用。
 *
 * <p>每个部位对应一个碰撞箱（{@link QuadrupedBuild#hitboxes()}），打中哪个箱就伤哪个部位。经脉两层：游炁层是脊、腹和四条腿，真炁层是颈、颅。</p>
 */
public final class QuadrupedAnatomy {
    public static final String TISSUE_HIDE = WildBeastContent.NAMESPACE + ":hide";
    public static final String TISSUE_MUSCLE = WildBeastContent.NAMESPACE + ":muscle";
    public static final String TISSUE_BONE = WildBeastContent.NAMESPACE + ":bone";
    public static final String TAG_NECK_MUSCLE = WildBeastContent.NAMESPACE + ":neck_muscle";
    public static final String TAG_JAW_MUSCLE = WildBeastContent.NAMESPACE + ":jaw_muscle";
    public static final String TAG_LEG_MUSCLE = WildBeastContent.NAMESPACE + ":leg_muscle";
    public static final String TAG_WANDERING_LAYER = WildBeastContent.NAMESPACE + ":layer_wandering_qi";
    public static final String TAG_TRUE_LAYER = WildBeastContent.NAMESPACE + ":layer_true_qi";
    public static final String TAG_BREATHING = WildBeastContent.NAMESPACE + ":breathing";
    /** 听觉：嚎、啸看受击者有没有这个功能的完好器官。 */
    public static final String TAG_HEARING = "meridian:hearing";
    public static final List<String> LEGS = List.of("front_left_leg", "front_right_leg", "hind_left_leg",
            "hind_right_leg");
    /** 游炁层：脊、腹、四腿。 */
    public static final List<String> WANDERING_CHANNELS = List.of("spine", "belly", "front_left_leg_channel",
            "front_right_leg_channel", "hind_left_leg_channel", "hind_right_leg_channel");
    /** 真炁层：颈、颅。 */
    public static final List<String> TRUE_CHANNELS = List.of("neck_channel", "skull_channel");
    public static final String BRAIN = "brain";
    public static final String HEART = "heart";
    public static final String LUNGS = "lungs";
    public static final String EARS = "ears";
    private static final double MUSCLE_HP = 10;
    private static final double ORGAN_PATH_METERS = 0.15;
    private static final double CHANNEL_LINK_METERS = 0.3;

    private QuadrupedAnatomy() { }

    /** 打中某个部位箱时用的瞄准组名：一组只有这一个部位，伤害附属就没得挑。 */
    public static String hitGroup(String part) {
        return "box_" + part;
    }

    public static BodyStructure structure(QuadrupedBuild build) {
        var body = BodyStructure.newBuilder();
        addPart(body, "head", "头", build.headHp());
        addPart(body, "neck", "颈", build.neckHp());
        addPart(body, "chest", "前躯", build.chestHp());
        addPart(body, "rump", "后躯", build.rumpHp());
        addPart(body, "front_left_leg", "左前腿", build.legHp());
        addPart(body, "front_right_leg", "右前腿", build.legHp());
        addPart(body, "hind_left_leg", "左后腿", build.legHp());
        addPart(body, "hind_right_leg", "右后腿", build.legHp());
        addPart(body, "tail", "尾", build.tailHp());

        addHidesAndBones(body, build.hideRatio());
        addMuscle(body, "head_muscle", "咬肌", "head", build.jaw(), TAG_JAW_MUSCLE);
        addMuscle(body, "neck_muscle", "颈肌", "neck", build.neck(), TAG_NECK_MUSCLE);
        addMuscle(body, "chest_muscle", "胸背肌", "chest", build.chest());
        addMuscle(body, "rump_muscle", "腰肌", "rump", build.loin());
        addMuscle(body, "tail_muscle", "尾肌", "tail", build.tail());
        for (String leg : LEGS) {
            addMuscle(body, leg + "_muscle", partName(body, leg) + "肌", leg,
                    leg.startsWith("front") ? build.foreleg() : build.hindleg(), TAG_LEG_MUSCLE);
        }

        addOrgans(body, "chest");

        addChannel(body, "spine", "脊脉", List.of("rump", "chest", "neck", "head"), 1, TAG_WANDERING_LAYER);
        addChannel(body, "belly", "腹脉", List.of("chest", "rump"), 1, TAG_WANDERING_LAYER);
        for (String leg : LEGS) {
            addChannel(body, leg + "_channel", partName(body, leg) + "脉", List.of(leg.startsWith("front") ? "chest" : "rump", leg), 0.5,
                    TAG_WANDERING_LAYER);
        }
        addChannel(body, "neck_channel", "颈脉", List.of("neck"), 0.5, TAG_TRUE_LAYER);
        addChannel(body, "skull_channel", "颅脉", List.of("head"), 0.5, TAG_TRUE_LAYER);

        link(body, "spine", "belly");
        for (String leg : LEGS) {
            link(body, "spine", leg + "_channel");
        }
        link(body, "spine", "neck_channel");
        link(body, "neck_channel", "skull_channel");
        organPath(body, LUNGS, "spine");
        organPath(body, LUNGS, "belly");
        organPath(body, HEART, "spine");
        return body.build();
    }

    /** 每个部位一层皮、一副骨；肌肉各族自己加。 */
    static void addHidesAndBones(BodyStructure.Builder body, double hideRatio) {
        for (var part : List.copyOf(body.getPartsList())) {
            String id = part.getId();
            String name = part.getDisplayName();
            addTissue(body, id + "_hide", name + "皮", TISSUE_HIDE, id, part.getMaxHp() * hideRatio);
            addTissue(body, id + "_bone", name + "骨", TISSUE_BONE, id, part.getMaxHp());
        }
    }

    /** 脑、耳在头里，心、肺在 trunk 这个部位里。 */
    static void addOrgans(BodyStructure.Builder body, String trunk) {
        body.addOrgans(organ(BRAIN, "脑", "brain", "head", 10, 100)
                .setEndurance(OrganEndurance.newBuilder().setEnduranceJoules(400).setMaximumWatts(15)
                        .setRecoveryHalfLifeSeconds(30)));
        body.addOrgans(organ(HEART, "心", "heart", trunk, 12, 150)
                .setEndurance(OrganEndurance.newBuilder().setEnduranceJoules(1200).setMaximumWatts(40)
                        .setRecoveryHalfLifeSeconds(30)));
        body.addOrgans(organ(LUNGS, "肺", "lung", trunk, 12, 300)
                .setIntake(OrganIntakeCapability.newBuilder().setMaxQiPerSecond(1.5))
                .setEndurance(OrganEndurance.newBuilder().setEnduranceJoules(800).setMaximumWatts(25)
                        .setRecoveryHalfLifeSeconds(15))
                .addTags(TAG_BREATHING));
        // 一对耳朵算一个器官。
        body.addOrgans(organ(EARS, "耳", "ear", "head", 4, 20).addTags(TAG_HEARING));
    }

    static void addPart(BodyStructure.Builder body, String id, String name, double hp) {
        body.addParts(PartDefinition.newBuilder().setId(id).setDisplayName(name).setMaxHp(hp));
    }

    private static String partName(BodyStructure.Builder body, String id) {
        return body.getPartsList().stream().filter(part -> part.getId().equals(id)).findFirst().orElseThrow()
                .getDisplayName();
    }

    private static void addTissue(BodyStructure.Builder body, String id, String name, String kind, String part,
                                  double hp) {
        var tissue = TissueDefinition.newBuilder().setId(id).setDisplayName(name).setKind(kind).setPartId(part)
                .setMaxHp(hp).setFatigueCapacity(100)
                .setCapacity(TissueCapacity.newBuilder().setStrengthNewtons(0).setBurstWatts(0).setEnduranceJoules(0));
        body.addTissues(tissue);
    }

    static void addMuscle(BodyStructure.Builder body, String id, String name, String part,
                          QuadrupedBuild.Muscle muscle, String... tags) {
        // 生前练过多少年由出生时算进容量（BeastGrowth），出生后不再长，不带训练参数。
        var tissue = TissueDefinition.newBuilder().setId(id).setDisplayName(name).setKind(TISSUE_MUSCLE)
                .setPartId(part).setMaxHp(MUSCLE_HP).setFatigueCapacity(100).setRecoveryHalfLifeSeconds(30)
                .setCapacity(TissueCapacity.newBuilder().setStrengthNewtons(muscle.strength()).setBurstWatts(muscle.burst())
                        .setEnduranceJoules(muscle.endurance()));
        body.addTissues(tissue.addAllTags(List.of(tags)));
    }

    private static OrganDefinition.Builder organ(String id, String name, String kind, String part, double hp,
                                                 double volume) {
        return OrganDefinition.newBuilder().setId(id).setDisplayName(name)
                .setKind(WildBeastContent.NAMESPACE + ":" + kind).setPartId(part).setMaxHp(hp)
                .setVolumeCapacity(volume).setThroughputPerSecond(1)
                .addPorts(port(id + ".in", PortDirection.INPUT))
                .addPorts(port(id + ".out", PortDirection.OUTPUT));
    }

    static void addChannel(BodyStructure.Builder body, String id, String name, List<String> parts,
                           double volume, String layer) {
        // 中轴的脊、腹 100 体积，其余 50，和人体的奇经、正经同级。
        body.addMeridians(MeridianDefinition.newBuilder().setId(id).setDisplayName(name).addAllPartIds(parts)
                .setLumenVolume(volume * 100).setWallVolume(volume * 100)
                .setThroughputPerSecond(1).setResilience(1).setFatigueCapacity(100)
                .addTags(layer)
                .addTags(channelTag(id))
                .addPorts(port(id + ".in", PortDirection.INPUT))
                .addPorts(port(id + ".out", PortDirection.OUTPUT)));
    }

    /** 每条经脉一个自己的标签，天生式按「开了哪几条」解锁（innate_unlock 只认标签）。 */
    public static String channelTag(String channelId) {
        return WildBeastContent.NAMESPACE + ":" + channelId.replace("_channel", "");
    }

    static void link(BodyStructure.Builder body, String first, String second) {
        passive(body, first, second);
        passive(body, second, first);
    }

    private static void passive(BodyStructure.Builder body, String from, String to) {
        body.addConnections(Connection.newBuilder().setId(from + ".to." + to)
                .setFrom(from + ".out").setTo(to + ".in").setResistance(0).setDistance(CHANNEL_LINK_METERS)
                .setPassiveQiFlow(PassiveQiFlow.newBuilder().setThroughputPerSecond(.5)
                        .setMaximumBatchQi(.25).setMinimumBatchQi(.0001)));
    }

    static void organPath(BodyStructure.Builder body, String organ, String channel) {
        // 器官和经脉双向相通，搬运由主动请求触发。
        for (String[] edge : new String[][] {{organ, channel}, {channel, organ}}) {
            body.addConnections(Connection.newBuilder().setId(edge[0] + ".to." + edge[1])
                    .setFrom(edge[0] + ".out").setTo(edge[1] + ".in").setResistance(0)
                    .setDistance(ORGAN_PATH_METERS));
        }
    }

    private static Port port(String id, PortDirection direction) {
        return Port.newBuilder().setId(id).setDirection(direction).build();
    }
}
