package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import java.util.List;

/**
 * 一种四足兽的底子：部位血量、「没练过」时的肌肉、站定时的部位箱。数值全是占位。
 *
 * @param hideRatio 皮的血量占所在部位的几成；熊这类皮厚的给高
 */
public record QuadrupedBuild(double headHp, double neckHp, double chestHp, double rumpHp, double legHp, double tailHp,
                             double hideRatio, Muscle jaw, Muscle neck, Muscle chest, Muscle loin, Muscle tail,
                             Muscle foreleg, Muscle hindleg, PartHitboxes hitboxes)
        implements BeastBuild {
    /** 力量（牛）、爆发（瓦）、耐力（焦）。 */
    public record Muscle(double strength, double burst, double endurance) { }

    @Override
    public BodyStructure structure() {
        return QuadrupedAnatomy.structure(this);
    }

    @Override
    public List<String> wanderingChannels() {
        return QuadrupedAnatomy.WANDERING_CHANNELS;
    }

    @Override
    public List<String> trueChannels() {
        return QuadrupedAnatomy.TRUE_CHANNELS;
    }

    @Override
    public String rig() {
        return "beast";
    }
}
