package dev.kizuna.meridian.wildbeasts.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.pb.BodyMessages.*;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.SplittableRandom;
import java.util.stream.Collectors;
import org.junit.Test;

public class SerpentBodyTest {
    private static final BeastSpecies VIPER = BeastSpecies.of("meridian_wild_beasts:viper").orElseThrow();
    private static final BodyTemplate TEMPLATE = WildBeastContent.template(VIPER);
    private static final TimeCursor NOW = TimeCursor.newBuilder().setDomain("test:clock").setEpoch("e")
            .setElapsedMillis(1000).build();

    @Test
    public void everyRankIsAValidLeglessBody() {
        for (var rank : BeastRank.values()) {
            for (long seed = 0; seed < 50; seed++) {
                var body = born(rank, seed);
                BodyProtobuf.fromMessage(body);
                assertEquals(VIPER.build().hitboxes().boxes().stream().map(PartBox::part).collect(Collectors.toSet()),
                        body.getStructure().getPartsList().stream().map(PartDefinition::getId)
                                .collect(Collectors.toSet()));
                assertEquals(6, body.getStructure().getMeridiansCount());
                long open = body.getMeridianStatesList().stream()
                        .filter(state -> state.getOpening().getStage() == MeridianOpeningStage.OPENED).count();
                switch (rank) {
                    case UNOPENED -> assertEquals(0, open);
                    case WANDERING -> assertTrue(open >= 1 && open <= 4);
                    case TRUE -> assertEquals(6, open);
                }
                assertFalse(BeastBody.lethal(body));
            }
        }
    }

    /** 盘着时中段、尾段收在脚下一小圈里；弹出去头比盘着多伸半格，够得着招式里写的那么远。 */
    @Test
    public void coiledBodyIsCompactAndTheStrikeReachesOut() {
        assertTrue("盘得太散：" + farthest("viper_coil", 0), farthest("viper_coil", 0) < 0.75);
        assertTrue("歇着没伸开：" + farthest("viper_idle", 0), farthest("viper_idle", 0) > 0.9);
        double coiled = ahead("viper_coil", 0);
        double struck = ahead("viper_strike", 0.25);
        assertTrue("弹得不够远：" + coiled + " → " + struck, struck > 1.4 && struck > coiled + 0.5);
    }

    @Test
    public void everyActHasATrack() {
        for (String clip : new String[] {"idle", "walk", "coil", "strike", "hiss", "hurt_l", "hurt_r", "death"}) {
            assertTrue(clip, VIPER.tracks().has("viper_" + clip));
        }
    }

    private static double farthest(String clip, double seconds) {
        double most = 0;
        for (var box : VIPER.build().hitboxes().boxes()) {
            if (box.part().equals("middle") || box.part().equals("rear")) {
                for (Vec corner : corners(clip, seconds, box)) {
                    most = Math.max(most, Math.hypot(corner.x(), corner.z()));
                }
            }
        }
        return most;
    }

    private static double ahead(String clip, double seconds) {
        double most = -9;
        for (var box : VIPER.build().hitboxes().boxes()) {
            if (box.part().equals("head")) {
                for (Vec corner : corners(clip, seconds, box)) {
                    most = Math.max(most, corner.z());
                }
            }
        }
        return most;
    }

    private static Vec[] corners(String clip, double seconds, PartBox box) {
        return PartHitboxes.corners(box, new PartHitboxes.Placed(Vec.ZERO, 0, 1), VIPER.tracks().pose(clip, seconds));
    }

    private static BodySnapshot born(BeastRank rank, long seed) {
        return BeastBody.born(TEMPLATE, VIPER, "meridian_humanoid:entity/x", NOW, rank, new SplittableRandom(seed));
    }
}
