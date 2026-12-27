package dev.kizuna.meridian.wildbeasts.server;

import java.util.List;
import java.util.Set;

/** 山狼什么时候放哪一招。会不会、冷却、真元由功法库在起手时判，这里只看情形。 */
public final class WolfMoves {
    public static final String POUNCE = WildBeastContent.NAMESPACE + ":pounce";
    public static final String REND = WildBeastContent.NAMESPACE + ":rend";
    public static final String HOWL = WildBeastContent.NAMESPACE + ":howl";
    /** 先叫同伴，再近身撕，够得着才扑。 */
    public static final List<String> PRIORITY = List.of(HOWL, REND, POUNCE);

    static final double REND_REACH = 1.7;
    static final double POUNCE_MIN = 2.5;
    static final double POUNCE_MAX = 5;
    static final double HOWL_MIN = 7;

    /**
     * @param distance 到目标的距离，格
     * @param clearPath 中间没有东西挡着
     * @param idlePackmates 附近还没盯上这个目标的同伴数
     */
    public record Situation(Set<String> known, double distance, boolean clearPath, int idlePackmates) {
        public Situation {
            known = Set.copyOf(known);
        }
    }

    private WolfMoves() { }

    /** 想放、也会的招，按先后；前一招被功法库拒了就试下一招。 */
    public static List<String> candidates(Situation situation) {
        return PRIORITY.stream().filter(situation.known()::contains).filter(move -> wants(move, situation)).toList();
    }

    private static boolean wants(String move, Situation s) {
        if (move.equals(HOWL)) {
            // 离得还远、对方来不及打断，又真有同伴可叫。
            return s.distance() >= HOWL_MIN && s.idlePackmates() > 0;
        }
        if (move.equals(REND)) {
            return s.distance() <= REND_REACH && s.clearPath();
        }
        return s.distance() >= POUNCE_MIN && s.distance() <= POUNCE_MAX && s.clearPath();
    }
}
