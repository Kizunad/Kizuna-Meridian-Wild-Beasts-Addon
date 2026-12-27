package dev.kizuna.meridian.wildbeasts.server;

import static dev.kizuna.meridian.wildbeasts.server.QuadrupedAnatomy.*;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import java.util.List;

/**
 * 蛇的构型：头、前段、中段、尾段 4 个部位，12 块组织、4 个器官、6 条经脉。没有腿，弹出去靠三段身子的肌肉。
 * 经脉两层：游炁层是脊、腹、盘、尾，真炁层是喉、颅。
 */
public final class SerpentAnatomy {
    /** 三段身子的肌肉：盘、弹都从这里出力。 */
    public static final String TAG_COIL_MUSCLE = WildBeastContent.NAMESPACE + ":coil_muscle";
    static final List<String> WANDERING_CHANNELS = List.of("spine", "belly", "coil_channel", "tail_channel");
    static final List<String> TRUE_CHANNELS = List.of("throat_channel", "skull_channel");

    private SerpentAnatomy() { }

    static BodyStructure structure(SerpentBuild build) {
        var body = BodyStructure.newBuilder();
        addPart(body, "head", "头", build.headHp());
        addPart(body, "front", "前段", build.frontHp());
        addPart(body, "middle", "中段", build.middleHp());
        addPart(body, "rear", "尾段", build.rearHp());
        addHidesAndBones(body, build.hideRatio());
        addMuscle(body, "head_muscle", "咬肌", "head", build.jaw(), TAG_NECK_MUSCLE, TAG_JAW_MUSCLE);
        addMuscle(body, "front_muscle", "前段肌", "front", build.front(), TAG_COIL_MUSCLE);
        addMuscle(body, "middle_muscle", "中段肌", "middle", build.middle(), TAG_COIL_MUSCLE);
        addMuscle(body, "rear_muscle", "尾段肌", "rear", build.rear(), TAG_COIL_MUSCLE);
        addOrgans(body, "front");

        addChannel(body, "spine", "脊脉", List.of("rear", "middle", "front", "head"), 1, TAG_WANDERING_LAYER);
        addChannel(body, "belly", "腹脉", List.of("front", "middle"), 1, TAG_WANDERING_LAYER);
        addChannel(body, "coil_channel", "盘脉", List.of("middle"), 0.5, TAG_WANDERING_LAYER);
        addChannel(body, "tail_channel", "尾脉", List.of("rear"), 0.5, TAG_WANDERING_LAYER);
        addChannel(body, "throat_channel", "喉脉", List.of("head", "front"), 0.5, TAG_TRUE_LAYER);
        addChannel(body, "skull_channel", "颅脉", List.of("head"), 0.5, TAG_TRUE_LAYER);

        link(body, "spine", "belly");
        link(body, "spine", "coil_channel");
        link(body, "coil_channel", "tail_channel");
        link(body, "spine", "throat_channel");
        link(body, "throat_channel", "skull_channel");
        organPath(body, LUNGS, "spine");
        organPath(body, LUNGS, "belly");
        organPath(body, HEART, "spine");
        return body.build();
    }
}
