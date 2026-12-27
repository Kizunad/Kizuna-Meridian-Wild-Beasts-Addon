package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.timeline.fabric.Timeline;
import dev.kizuna.meridian.timeline.server.Report;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;

/** 猎到少见的野兽，记一笔进时间线：虎王、玄蛇、通了炁的头狼。寻常的不记。 */
final class BeastDeeds {
    static final String TIGER_KING = "tiger_king_hunted";
    static final String DARK_SERPENT = "dark_serpent_hunted";
    static final String PACK_LEADER = "pack_leader_hunted";
    private static final Map<String, String> BY_SPECIES =
            Map.of("white_brow_tiger", TIGER_KING, "dark_serpent", DARK_SERPENT);

    private BeastDeeds() { }

    /** 死的这只算哪一笔；不值得记的返回空串。 */
    static String of(WildBeast beast) {
        if (beast instanceof MountainWolf wolf) {
            return wolf.isAgedLeader() ? PACK_LEADER : "";
        }
        return BY_SPECIES.getOrDefault(beast.species().id(), "");
    }

    /** 记在最后伤它的玩家名下，流血、中毒拖死的也算。 */
    static void slain(WildBeast beast, String deed) {
        if (deed.isEmpty() || !(beast.getKillCredit() instanceof ServerPlayer hunter)) {
            return;
        }
        String key = WildBeastEntities.id(deed).toString().replace(':', '/') + "/" + beast.getStringUUID();
        Timeline.record(hunter.level().getServer(), Report.of(key, WildBeastEntities.id(deed).toString(),
                hunter.getStringUUID(), "", Timeline.place(hunter.level(), beast.blockPosition(), "")));
    }
}
