package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodyStructure;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import java.util.List;

/** 一种兽的底子：身体长什么样由各族自己写，出生、致死、部位箱这些公共的地方只认这几样。 */
public sealed interface BeastBuild permits QuadrupedBuild, AvianBuild, SerpentBuild {
    /** 剪辑没动时的部位箱。 */
    PartHitboxes hitboxes();

    BodyStructure structure();

    /** 游炁层的经脉。 */
    List<String> wanderingChannels();

    /** 真炁层的经脉。 */
    List<String> trueChannels();

    /** 剪辑用 PA 的哪副骨架。 */
    String rig();
}
