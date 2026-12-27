package dev.kizuna.meridian.wildbeasts.server.hitbox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes.Placed;
import java.util.SplittableRandom;
import org.junit.Test;

public class PartHitboxesTest {
    private static final PartHitboxes WOLF = BeastSpecies.MOUNTAIN_WOLF.build().hitboxes();

    /** 从身侧对着每个箱子的中心各打一下，不论它在哪儿、朝哪儿、多大，都打中那个部位。 */
    @Test
    public void aimingAtABoxHitsThatPart() {
        for (double yaw = -3; yaw < 3; yaw += 0.7) {
            for (double scale : new double[] {0.8, 1, 1.12}) {
                var body = new Placed(new Vec(100.5, 64, -30.25), yaw, scale);
                for (var box : WOLF.boxes()) {
                    double side = box.center().x() < 0 ? -3 : 3;
                    var from = body.toWorld(box.center().plus(new Vec(side, 0, 0)));
                    var to = body.toWorld(box.center().minus(new Vec(side, 0, 0)));
                    assertEquals(box.part(), WOLF.clip(body, PartPose.STANDING, from, to, 0).orElseThrow().part());
                }
            }
        }
    }

    /** 四条腿中间、肚子底下是空的，箭从那里穿过去。 */
    @Test
    public void theGapUnderTheBellyIsEmpty() {
        var body = new Placed(Vec.ZERO, 0, 1);
        var from = new Vec(3, 0.2, -0.05);
        var to = new Vec(-3, 0.2, -0.05);
        assertTrue(WOLF.clip(body, PartPose.STANDING, from, to, 0).isEmpty());
    }

    /** 头往前探，头的箱跟着往前：原来的位置打空，新的位置打中头。 */
    @Test
    public void boxesFollowThePose() {
        var body = new Placed(Vec.ZERO, 0, 1);
        PartPose lunge = part -> part.equals("head") ? new Turn(Vec.ZERO, 0, 0, 0, new Vec(0, -0.2, 0.6)) : Turn.NONE;
        var old = new Vec(0, 0.98, 0.85);
        assertEquals("head", WOLF.clip(body, PartPose.STANDING, old.plus(new Vec(2, 0, 0)), old.minus(new Vec(2, 0, 0)),
                0).orElseThrow().part());
        assertTrue(WOLF.clip(body, lunge, old.plus(new Vec(2, 0, 0)), old.minus(new Vec(2, 0, 0)), 0).isEmpty());
        var moved = new Vec(0, 0.72, 1.34);
        assertEquals("head", WOLF.clip(body, lunge, moved.plus(new Vec(2, 0, 0)), moved.minus(new Vec(2, 0, 0)), 0)
                .orElseThrow().part());
    }

    @Test
    public void turnsUndoThemselves() {
        var random = new SplittableRandom(7);
        for (int i = 0; i < 200; i++) {
            var turn = new Turn(point(random), random.nextDouble(-3, 3), random.nextDouble(-3, 3),
                    random.nextDouble(-3, 3), point(random));
            var point = point(random);
            assertEquals(0, turn.undo(turn.apply(point)).minus(point).length(), 1e-9);
        }
        // 角度的方向：低头为正，向左为正。
        assertTrue(new Turn(Vec.ZERO, 0.5, 0, 0, Vec.ZERO).apply(new Vec(0, 0, 1)).y() < 0);
        assertTrue(new Turn(Vec.ZERO, 0, 0.5, 0, Vec.ZERO).apply(new Vec(0, 0, 1)).x() > 0);
    }

    @Test
    public void nearestPicksTheClosestBox() {
        var body = new Placed(Vec.ZERO, 0, 1);
        assertEquals("tail", WOLF.nearest(body, PartPose.STANDING, new Vec(1, 0.62, -1.2), new Vec(-1, 0.62, -1.2)));
        assertEquals("head", WOLF.nearest(body, PartPose.STANDING, new Vec(1, 1.3, 0.8), new Vec(-1, 1.3, 0.8)));
    }

    private static Vec point(SplittableRandom random) {
        return new Vec(random.nextDouble(-2, 2), random.nextDouble(-2, 2), random.nextDouble(-2, 2));
    }
}
