package dev.kizuna.meridian.wildbeasts.server;

import static dev.kizuna.meridian.wildbeasts.server.QuadrupedAnatomy.*;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import java.util.List;

/**
 * 鸟的构型：头颈、躯干、左翼、右翼、爪 5 个部位，16 块组织、4 个器官、7 条经脉。尾羽算在躯干里，两只脚算一个部位、各有各的肌肉。
 * 经脉两层：游炁层是脊、胸、两翼和爪，真炁层是喉、颅。
 */
public final class AvianAnatomy {
    /** 胸肌和两翼的肌肉：飞行的力气从这里出。 */
    public static final String TAG_FLIGHT_MUSCLE = WildBeastContent.NAMESPACE + ":flight_muscle";
    public static final List<String> WINGS = List.of("left_wing", "right_wing");
    static final List<String> WANDERING_CHANNELS = List.of("spine", "breast", "left_wing_channel",
            "right_wing_channel", "talons_channel");
    static final List<String> TRUE_CHANNELS = List.of("throat_channel", "skull_channel");

    private AvianAnatomy() { }

    static BodyStructure structure(AvianBuild build) {
        var body = BodyStructure.newBuilder();
        addPart(body, "head", "头", build.headHp());
        addPart(body, "body", "躯干", build.bodyHp());
        addPart(body, "left_wing", "左翼", build.wingHp());
        addPart(body, "right_wing", "右翼", build.wingHp());
        addPart(body, "talons", "爪", build.talonsHp());
        addHidesAndBones(body, build.hideRatio());
        addMuscle(body, "head_muscle", "颈肌", "head", build.neck(), TAG_NECK_MUSCLE, TAG_JAW_MUSCLE);
        addMuscle(body, "body_muscle", "胸肌", "body", build.breast(), TAG_FLIGHT_MUSCLE);
        addMuscle(body, "left_wing_muscle", "左翼肌", "left_wing", build.wing(), TAG_FLIGHT_MUSCLE);
        addMuscle(body, "right_wing_muscle", "右翼肌", "right_wing", build.wing(), TAG_FLIGHT_MUSCLE);
        addMuscle(body, "left_talon_muscle", "左腿肌", "talons", build.leg(), TAG_LEG_MUSCLE);
        addMuscle(body, "right_talon_muscle", "右腿肌", "talons", build.leg(), TAG_LEG_MUSCLE);
        addOrgans(body, "body");

        addChannel(body, "spine", "脊脉", List.of("body", "head"), 1, TAG_WANDERING_LAYER);
        addChannel(body, "breast", "胸脉", List.of("body"), 1, TAG_WANDERING_LAYER);
        addChannel(body, "left_wing_channel", "左翼脉", List.of("body", "left_wing"), 0.5, TAG_WANDERING_LAYER);
        addChannel(body, "right_wing_channel", "右翼脉", List.of("body", "right_wing"), 0.5, TAG_WANDERING_LAYER);
        addChannel(body, "talons_channel", "爪脉", List.of("body", "talons"), 0.5, TAG_WANDERING_LAYER);
        addChannel(body, "throat_channel", "喉脉", List.of("head"), 0.5, TAG_TRUE_LAYER);
        addChannel(body, "skull_channel", "颅脉", List.of("head"), 0.5, TAG_TRUE_LAYER);

        link(body, "spine", "breast");
        link(body, "breast", "left_wing_channel");
        link(body, "breast", "right_wing_channel");
        link(body, "spine", "talons_channel");
        link(body, "spine", "throat_channel");
        link(body, "throat_channel", "skull_channel");
        organPath(body, LUNGS, "spine");
        organPath(body, LUNGS, "breast");
        organPath(body, HEART, "spine");
        return body.build();
    }
}
