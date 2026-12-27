package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild.Muscle;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import java.util.List;

/**
 * 一种蛇的底子：部位血量、「没练过」时的肌肉、毒、身子伸直时的部位箱。数值全是占位。
 *
 * @param hideRatio 鳞皮的血量占所在部位的几成
 * @param jaw 颈和咬肌合成一组，咬用它
 */
public record SerpentBuild(double headHp, double frontHp, double middleHp, double rearHp, double hideRatio, Muscle jaw,
                           Muscle front, Muscle middle, Muscle rear, Venom venom, PartHitboxes hitboxes)
        implements BeastBuild {
    /** 毒囊满的时候咬一口中毒多久，咬空了要多久才攒满，单位秒。 */
    public record Venom(double seconds, double refill) { }

    @Override
    public BodyStructure structure() {
        return SerpentAnatomy.structure(this);
    }

    @Override
    public List<String> wanderingChannels() {
        return SerpentAnatomy.WANDERING_CHANNELS;
    }

    @Override
    public List<String> trueChannels() {
        return SerpentAnatomy.TRUE_CHANNELS;
    }

    @Override
    public String rig() {
        return "serpent";
    }
}
