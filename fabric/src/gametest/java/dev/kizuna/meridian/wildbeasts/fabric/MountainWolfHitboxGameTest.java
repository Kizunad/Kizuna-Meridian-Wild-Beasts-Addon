package dev.kizuna.meridian.wildbeasts.fabric;

import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.body;
import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.commanded;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.protocol.pb.BodyMessages.PartState;
import dev.kizuna.meridian.technique.fabric.world.TechniquePlacementScope;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.Placement;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** 打中哪个箱就伤哪个部位，一次随机都没有：近战、箭、式的两条伤害路都走这一套。 */
public final class MountainWolfHitboxGameTest {
    private static final int REPEATS = 5;
    /** 连打几下也打不坏最不经打的尾巴；打坏了剩下的伤会散到全身，就看不出落点了。 */
    private static final float LIGHT = 0.5F;
    private static final double REACH = 1.5;

    @GameTest
    public void meleeHurtsExactlyThePartUnderTheCrosshair(GameTestHelper test) {
        for (var box : boxes()) {
            var wolf = posed(test);
            var player = test.makeMockServerPlayerInLevel();
            aim(player, wolf, box);
            var seen = ProjectileUtil.getHitResultOnViewVector(player, entity -> entity == wolf, 3);
            test.assertTrue(seen instanceof EntityHitResult hit && hit.getEntity() == wolf,
                    "准星对着" + box.part() + "却没选中山狼");
            for (int i = 0; i < REPEATS; i++) {
                wolf.invulnerableTime = 0;
                wolf.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(player), LIGHT);
            }
            expect(test, wolf, box.part(), "近战");
            player.discard();
            wolf.discard();
        }
        test.succeed();
    }

    @GameTest(maxTicks = 200)
    public void arrowsHurtThePartTheyStrike(GameTestHelper test) {
        shoot(test, 0);
    }

    private static void shoot(GameTestHelper test, int index) {
        if (index == boxes().size()) {
            test.succeed();
            return;
        }
        var box = boxes().get(index);
        var wolf = posed(test);
        Vec3 target = center(wolf, box);
        Vec3 side = side(wolf, box);
        var arrow = new Arrow(EntityTypes.ARROW, test.getLevel());
        arrow.setNoGravity(true);
        arrow.setPos(target.add(side.scale(REACH)));
        arrow.setDeltaMovement(side.scale(-1));
        test.getLevel().addFreshEntity(arrow);
        test.runAfterDelay(5, () -> {
            expect(test, wolf, box.part(), "箭");
            arrow.discard();
            wolf.discard();
            shoot(test, index + 1);
        });
    }

    @GameTest
    public void theBigBoxOutsideThePartsIsNotHit(GameTestHelper test) {
        var wolf = posed(test);
        // 腹下两腿之间：在原来的大箱里，不在任何部位箱里。
        Vec3 belly = wolf.position().add(0, 0.2, -0.05);
        Vec3 from = belly.add(2, 0, 0);
        Vec3 to = belly.add(-2, 0, 0);
        test.assertTrue(wolf.getBoundingBox().clip(from, to).isPresent(), "这条线本该穿过大箱");
        var zombie = EntityTypes.ZOMBIE.create(test.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(from);
        test.assertTrue(ProjectileUtil.getEntityHitResult(zombie, from, to, wolf.getBoundingBox().inflate(3),
                entity -> entity == wolf, 100) == null, "腹下空档也打中了");
        wolf.discard();
        test.succeed();
    }

    @GameTest
    public void formsIgnoreTheirPlacementAndUseTheBoxes(GameTestHelper test) {
        var placement = Placement.newBuilder().setMain("torso").setLow("legs").setHigh("head").build();
        for (var box : boxes()) {
            var wolf = posed(test);
            var player = test.makeMockServerPlayerInLevel();
            aim(player, wolf, box);
            var source = test.getLevel().damageSources().playerAttack(player);
            TechniquePlacementScope.land(player, wolf, source, placement, () -> {
                // 直接伤害那条路先问部位再扣，和普通受伤入口问的是同一个地方。
                var direct = VanillaDamageFabric.aimedPart(wolf, source);
                test.assertTrue(direct.equals(Optional.of(box.part())), "直接伤害落在 " + direct + "，该是 " + box.part());
                return wolf.hurtServer(test.getLevel(), source, 1);
            });
            expect(test, wolf, box.part(), "式");
            player.discard();
            wolf.discard();
        }
        test.succeed();
    }

    /** 走着的狼：腿迈到最前那一处，站姿的腿箱够不着，也要打得中这条腿。 */
    @GameTest
    public void aLegCanBeHitWhereItSteps(GameTestHelper test) {
        var leg = boxes().stream().filter(box -> box.part().equals("front_left_leg")).findFirst().orElseThrow();
        var wolf = posed(test);
        // 上一刻在身后一点，一秒走一格多，正是走步。
        wolf.zo = wolf.getZ() - 0.06;
        var paw = leg.center().plus(new Vec(0, -leg.half().y() * 0.8, 0));
        var furthest = wolf.partPose().sweep(leg.id()).stream().map(turn -> turn.apply(paw))
                .max(java.util.Comparator.comparingDouble(Vec::z)).orElseThrow();
        test.assertTrue(furthest.z() > paw.z() + leg.half().z(), "腿没往前迈：" + furthest);
        var target = wolf.position().add(furthest.x(), furthest.y(), furthest.z());
        var player = test.makeMockServerPlayerInLevel();
        player.setPos(target.x + REACH, target.y - player.getEyeHeight(), target.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
        test.assertTrue(ProjectileUtil.getHitResultOnViewVector(player, entity -> entity == wolf, 3)
                instanceof EntityHitResult, "准星对着迈出去的前掌却没选中山狼");
        wolf.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(player), LIGHT);
        expect(test, wolf, leg.part(), "走着时近战");
        player.discard();
        wolf.discard();
        test.succeed();
    }

    @GameTest
    public void theHeadBoxTurnsWithTheHead(GameTestHelper test) {
        var wolf = posed(test);
        var straight = center(wolf, head());
        wolf.setYHeadRot(wolf.yBodyRot + 50);
        var turned = center(wolf, head());
        test.assertTrue(straight.distanceTo(turned) > 0.2, "头转了 50 度，箱只挪了 " + straight.distanceTo(turned));
        // 原版朝向角变大是往右转，身体朝 +z 时右边是 -x。
        test.assertTrue(turned.x < straight.x - 0.1, "头箱转反了：" + straight + " → " + turned);
        wolf.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 60)
    public void theHeadBoxGoesOutWithThePounce(GameTestHelper test) {
        var wolf = posed(test);
        double before = center(wolf, head()).z;
        wolf.act(BeastAct.POUNCE);
        // 0.7 秒：腾空、嘴张到最前。
        test.runAfterDelay(14, () -> {
            double out = center(wolf, head()).z - before;
            test.assertTrue(out > 0.2, "扑出去时头箱只往前了 " + out);
            var player = test.makeMockServerPlayerInLevel();
            aim(player, wolf, head());
            wolf.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(player), LIGHT);
            expect(test, wolf, "head", "扑出去时近战");
            test.assertTrue(wolf.act() == BeastAct.POUNCE, "扑到一半挨打改做了 " + wolf.act());
            player.discard();
        });
        test.runAfterDelay(35, () -> {
            test.assertTrue(wolf.act() == BeastAct.NONE, "扑完了还在 " + wolf.act());
            wolf.discard();
            test.succeed();
        });
    }

    @GameTest
    public void theSideThatWasHitPicksTheReaction(GameTestHelper test) {
        for (int side : new int[] {1, -1}) {
            var wolf = posed(test);
            var player = test.makeMockServerPlayerInLevel();
            // 身体朝 +z，左边是 +x。
            player.setPos(wolf.position().add(side * REACH, 0, 0));
            player.lookAt(EntityAnchorArgument.Anchor.EYES, center(wolf, head()));
            wolf.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(player), LIGHT);
            var wanted = side > 0 ? BeastAct.HURT_LEFT : BeastAct.HURT_RIGHT;
            test.assertTrue(wolf.act() == wanted, "从" + (side > 0 ? "左" : "右") + "边打，反应是 " + wolf.act());
            player.discard();
            wolf.discard();
        }
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void theDeadWolfLiesDownBeforeItVanishes(GameTestHelper test) {
        var wolf = posed(test);
        double standing = center(wolf, head()).y;
        wolf.kill(test.getLevel());
        test.runAfterDelay(40, () -> {
            test.assertTrue(!wolf.isRemoved(), "倒毙还没播完就收走了");
            test.assertTrue(wolf.act() == BeastAct.DEATH, "死了却在做 " + wolf.act());
            test.assertTrue(center(wolf, head()).y < standing - 0.5, "躺下以后头箱没落地");
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(wolf.isRemoved(), "尸体没收走");
            test.succeed();
        });
    }

    @GameTest
    public void fallsNeverHurtTheHead(GameTestHelper test) {
        for (int i = 0; i < 20; i++) {
            var wolf = posed(test);
            wolf.hurtServer(test.getLevel(), test.getLevel().damageSources().fall(), 1);
            var hurt = hurt(wolf);
            test.assertTrue(!hurt.isEmpty() && !hurt.contains("head") && !hurt.contains("neck"), "摔伤落在 " + hurt);
            wolf.discard();
        }
        test.succeed();
    }

    private static java.util.List<PartBox> boxes() {
        return dev.kizuna.meridian.wildbeasts.server.BeastSpecies.MOUNTAIN_WOLF.build().hitboxes().boxes();
    }

    private static PartBox head() {
        return boxes().stream().filter(box -> box.part().equals("head")).findFirst().orElseThrow();
    }

    private static MountainWolf posed(GameTestHelper test) {
        var wolf = commanded(test, HumanoidTier.MORTAL);
        wolf.setNoAi(true);
        wolf.setNoGravity(true);
        wolf.setDeltaMovement(Vec3.ZERO);
        wolf.setYRot(0);
        wolf.setXRot(0);
        wolf.setYBodyRot(0);
        wolf.setYHeadRot(0);
        return wolf;
    }

    private static Vec3 center(MountainWolf wolf, PartBox box) {
        var corners = PartHitboxes.corners(box, wolf.placed(), wolf.partPose());
        Vec middle = corners[0].plus(corners[7]).times(0.5);
        return new Vec3(middle.x(), middle.y(), middle.z());
    }

    /** 从哪一侧打过去不会先碰到别的部位：右腿从右边，其余从左边。身体朝 +z，左边是 +x。 */
    private static Vec3 side(MountainWolf wolf, PartBox box) {
        return new Vec3(box.center().x() < 0 ? -1 : 1, 0, 0);
    }

    private static void aim(LivingEntity attacker, MountainWolf wolf, PartBox box) {
        Vec3 target = center(wolf, box);
        Vec3 eye = target.add(side(wolf, box).scale(REACH));
        attacker.setPos(eye.x, eye.y - attacker.getEyeHeight(), eye.z);
        attacker.lookAt(EntityAnchorArgument.Anchor.EYES, target);
    }

    private static void expect(GameTestHelper test, MountainWolf wolf, String part, String way) {
        var hurt = hurt(wolf);
        test.assertTrue(hurt.equals(Set.of(part)), way + "打" + part + "，伤的是 " + hurt);
    }

    private static Set<String> hurt(MountainWolf wolf) {
        var body = body(wolf);
        Map<String, Double> full = body.getStructure().getPartsList().stream()
                .collect(Collectors.toMap(part -> part.getId(), part -> part.getMaxHp()));
        return body.getPartStatesList().stream().filter(part -> part.getHp() < full.get(part.getId()) - 1e-9)
                .map(PartState::getId).collect(Collectors.toCollection(TreeSet::new));
    }
}
