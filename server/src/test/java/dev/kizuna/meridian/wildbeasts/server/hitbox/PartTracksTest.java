package dev.kizuna.meridian.wildbeasts.server.hitbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes.Placed;
import org.junit.Test;

public final class PartTracksTest {
    private static final PartHitboxes BOXES = BeastSpecies.MOUNTAIN_WOLF.build().hitboxes();
    private static final PartTracks TRACKS = BeastSpecies.MOUNTAIN_WOLF.tracks();
    private static final Placed HERE = new Placed(Vec.ZERO, 0, 1);

    private static Vec center(String part, String clip, double seconds) {
        var box = BOXES.boxes().stream().filter(candidate -> candidate.part().equals(part)).findFirst().orElseThrow();
        var corners = PartHitboxes.corners(box, HERE, TRACKS.pose(clip, seconds));
        return corners[0].plus(corners[7]).times(0.5);
    }

    @Test
    public void pounceThrowsTheHeadForwardAndComesBack() {
        double start = center("head", "mountain_wolf_pounce", 0).z();
        double furthest = 0;
        for (double at = 0; at < 1.5; at += 0.05) {
            furthest = Math.max(furthest, center("head", "mountain_wolf_pounce", at).z());
        }
        assertTrue("扑出去头只往前了 " + (furthest - start), furthest > start + 0.2);
        assertEquals(start, center("head", "mountain_wolf_pounce", 1.5).z(), 0.01);
    }

    @Test
    public void howlRaisesTheHead() {
        assertTrue(center("head", "mountain_wolf_howl", 1.8).y() > center("head", "mountain_wolf_howl", 0).y() + 0.1);
    }

    /** 从侧面照着一圈步子里每一拍的脚打，都要打中这条腿这一边；站姿的箱子会漏掉一些。 */
    @Test
    public void everyStepOfAStrideCanBeHit() {
        for (var species : BeastSpecies.values()) {
            for (String gait : new String[] {"walk", "trot", "run"}) {
                if (!species.gaits().containsKey("trot")) {
                    continue;
                }
                String clip = species.clip(gait);
                var tracks = species.tracks();
                int missedStanding = 0;
                for (var box : species.build().hitboxes().boxes()) {
                    if (!PartBox.leg(box.id())) {
                        continue;
                    }
                    for (double at = 0; at <= tracks.seconds(clip); at += 0.05) {
                        Vec foot = tracks.pose(clip, at).of(box.id()).apply(box.center());
                        Vec from = new Vec(Math.signum(foot.x()) * 4, foot.y(), foot.z());
                        var hit = species.build().hitboxes().clip(HERE, tracks.stride(clip), from, foot, 0);
                        assertTrue(species.id() + " " + gait + " " + box.id() + " 第 " + at + " 秒打空", hit.isPresent());
                        if (species.build().hitboxes().clip(HERE, PartPose.STANDING, from, foot, 0).isEmpty()) {
                            missedStanding++;
                        }
                    }
                }
                assertTrue(species.id() + " " + gait + " 站姿的箱子也没漏过，这条测不出东西", missedStanding > 0);
            }
        }
    }

    @Test
    public void stalkingLowersTheHeadBox() {
        var head = BOXES.boxes().stream().filter(box -> box.id().equals("head")).findFirst().orElseThrow();
        double low = TRACKS.stride("mountain_wolf_stalk").of("head").apply(head.center()).y();
        assertTrue("低伏着，头箱还在 " + low, low < head.center().y() - 0.15);
    }

    @Test
    public void sniffingTakesTheHeadBoxDown() {
        double low = center("head", "mountain_wolf_sniff", 2.5).y();
        assertTrue("低着头，头箱还在 " + low, low < center("head", "mountain_wolf_howl", 0).y() - 0.25);
    }

    @Test
    public void deathEndsWithEveryBoxOnTheGround() {
        // 过了结尾停在末帧。
        for (var box : BOXES.boxes()) {
            double low = Double.POSITIVE_INFINITY;
            for (var corner : PartHitboxes.corners(box, HERE, TRACKS.pose("mountain_wolf_death", 9))) {
                low = Math.min(low, corner.y());
            }
            assertTrue(box.part() + " 离地 " + low, low < 0.35);
        }
        assertTrue(center("chest", "mountain_wolf_death", 9).y() < 0.3);
    }

    @Test
    public void framesBlendInBetween() {
        double before = center("head", "mountain_wolf_pounce", 0.60).z();
        double after = center("head", "mountain_wolf_pounce", 0.65).z();
        double middle = center("head", "mountain_wolf_pounce", 0.625).z();
        assertEquals((before + after) / 2, middle, 0.02);
    }

    @Test
    public void unknownClipIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> TRACKS.pose("mountain_wolf_dance", 0));
    }
}
