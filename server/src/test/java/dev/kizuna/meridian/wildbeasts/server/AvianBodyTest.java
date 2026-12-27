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

public class AvianBodyTest {
    private static final TimeCursor NOW = TimeCursor.newBuilder().setDomain("test:clock").setEpoch("e")
            .setElapsedMillis(1000).build();
    private static final BeastSpecies EAGLE = BeastSpecies.of("meridian_wild_beasts:eagle").orElseThrow();
    private static final BodyTemplate TEMPLATE = WildBeastContent.template(EAGLE);

    @Test
    public void huntersKeepToTheNightAndTheRestToTheDay() {
        for (var species : BeastSpecies.values()) {
            boolean night = species.temper().hunts();
            assertEquals(species.id(), 1, species.outAndAbout(night), 0);
            assertEquals(species.id(), 1.0 / 3, species.outAndAbout(!night), 1e-9);
        }
        assertFalse(EAGLE.temper().hunts());
        assertTrue(BeastSpecies.MOUNTAIN_WOLF.temper().hunts());
    }

    @Test
    public void everyRankIsAValidWingedBody() {
        for (var rank : BeastRank.values()) {
            for (long seed = 0; seed < 50; seed++) {
                var body = born(rank, seed);
                BodyProtobuf.fromMessage(body);
                assertEquals(EAGLE.build().hitboxes().boxes().stream().map(PartBox::part).collect(Collectors.toSet()),
                        body.getStructure().getPartsList().stream().map(PartDefinition::getId)
                                .collect(Collectors.toSet()));
                assertEquals(7, body.getStructure().getMeridiansCount());
                long open = body.getMeridianStatesList().stream()
                        .filter(state -> state.getOpening().getStage() == MeridianOpeningStage.OPENED).count();
                switch (rank) {
                    case UNOPENED -> assertEquals(0, open);
                    case WANDERING -> assertTrue(open >= 1 && open <= 5);
                    case TRUE -> assertEquals(7, open);
                }
                assertFalse(BeastBody.lethal(body));
            }
        }
    }

    @Test
    public void flightMusclesAreBreastAndBothWings() {
        assertEquals(java.util.Set.of("body_muscle", "left_wing_muscle", "right_wing_muscle"),
                TEMPLATE.getStructure().getTissuesList().stream()
                        .filter(tissue -> tissue.getTagsList().contains(AvianAnatomy.TAG_FLIGHT_MUSCLE))
                        .map(TissueDefinition::getId).collect(Collectors.toSet()));
    }

    /** 收翅站着时两翼贴身，比平展时窄得多；站姿和飞行各有各的箱子。 */
    @Test
    public void foldedWingsStayCloseAndSpreadWingsReachOut() {
        assertTrue("站着的翅膀伸得太开：" + span("eagle_perch"), span("eagle_perch") < 0.9);
        assertTrue("飞着的翅膀没张开：" + span("eagle_soar"), span("eagle_soar") > 2);
    }

    @Test
    public void everyActHasATrack() {
        for (String clip : new String[] {"strike", "peck", "call", "takeoff", "land", "hurt_l", "hurt_r", "air_hurt_l",
            "air_hurt_r", "death", "perch", "flap", "soar", "stoop", "fall"}) {
            assertTrue(clip, EAGLE.tracks().has("eagle_" + clip));
        }
    }

    private static double span(String clip) {
        var pose = EAGLE.tracks().pose(clip, 0);
        var still = new PartHitboxes.Placed(Vec.ZERO, 0, 1);
        double most = 0;
        for (var box : EAGLE.build().hitboxes().boxes()) {
            for (Vec corner : PartHitboxes.corners(box, still, pose)) {
                most = Math.max(most, Math.abs(corner.x()));
            }
        }
        return most * 2;
    }

    private static BodySnapshot born(BeastRank rank, long seed) {
        return BeastBody.born(TEMPLATE, EAGLE, "meridian_humanoid:entity/x", NOW, rank, new SplittableRandom(seed));
    }
}
