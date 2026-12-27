package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild.Muscle;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import java.util.List;

/**
 * 一种鸟的底子：部位血量、「没练过」时的肌肉、飞得多快多高、翅膀平展时的部位箱。数值全是占位。
 *
 * @param hideRatio 皮羽的血量占所在部位的几成
 * @param neck 颈和咬肌合成一组，啄用它
 * @param breast 胸肌，飞得快不快看它和两翼
 */
public record AvianBuild(double headHp, double bodyHp, double wingHp, double talonsHp, double hideRatio, Muscle neck,
                         Muscle breast, Muscle wing, Muscle leg, Flight flight, PartHitboxes hitboxes)
        implements BeastBuild {
    /** 平飞、俯冲各多快（格每秒），平常飞多高（格），起飞剪辑里两脚第几刻离地。 */
    public record Flight(double cruise, double stoop, double height, int liftOffTicks) { }

    @Override
    public BodyStructure structure() {
        return AvianAnatomy.structure(this);
    }

    @Override
    public List<String> wanderingChannels() {
        return AvianAnatomy.WANDERING_CHANNELS;
    }

    @Override
    public List<String> trueChannels() {
        return AvianAnatomy.TRUE_CHANNELS;
    }

    @Override
    public String rig() {
        return "avian";
    }
}
