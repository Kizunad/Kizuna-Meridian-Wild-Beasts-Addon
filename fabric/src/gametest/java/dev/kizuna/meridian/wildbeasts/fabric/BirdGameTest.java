package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesBirths;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.Vec3;

/** 鹰：能起飞、能落下、从空里扑得着、死在半空先掉下来、打哪儿伤哪儿。鹤：挨打只飞走不还手，一只起舞同伴跟着跳。 */
public final class BirdGameTest {
    private static final BlockPos SPOT = new BlockPos(3, 2, 3);
    private static final int SETTLE = 10;

    @GameTest(maxTicks = 100)
    public void takesOffAndStaysUp(GameTestHelper test) {
        Bird bird = born(test);
        double floor = bird.getY();
        test.runAfterDelay(SETTLE, () -> {
            bird.takeOff();
            test.assertTrue(bird.act() == BeastAct.TAKEOFF, "没做起跳：" + bird.act());
        });
        test.succeedWhen(() -> test.assertTrue(bird.winged() && bird.getY() > floor + 2.5,
                "没飞起来：" + bird.motion() + " " + (bird.getY() - floor)));
    }

    @GameTest(maxTicks = 100)
    public void strikesFromTheAir(GameTestHelper test) {
        Bird bird = born(test);
        bird.removeFreeWill();
        var prey = EntityTypes.RABBIT.create(test.getLevel(), EntitySpawnReason.COMMAND);
        prey.setNoAi(true);
        prey.snapTo(bird.position().add(0, 0, 2), 180, 0);
        test.getLevel().addFreshEntity(prey);
        float whole = prey.getHealth();
        test.runAfterDelay(SETTLE, () -> {
            bird.snapTo(bird.position().add(0, 1, 1.2), 0, 0);
            bird.flyTo(prey.position(), 4, true);
            test.assertTrue(bird.winged(), "没张开翅膀");
            var technique = bird.species().qualifiedId() + "_strike";
            Ground.cast(test, bird, prey, technique);
        });
        test.onEachTick(() -> {
            if (bird.winged()) {
                bird.flyTo(prey.position().add(0, 0.5, 0), 4, true);
            }
        });
        test.succeedWhen(() -> test.assertTrue(prey.getHealth() < whole || !prey.isAlive(), "没抓着"));
    }

    @GameTest(maxTicks = 100)
    public void deadInTheAirFallsBeforeLyingDown(GameTestHelper test) {
        Bird bird = born(test);
        bird.removeFreeWill();
        double floor = bird.getY();
        test.runAfterDelay(SETTLE, () -> {
            bird.snapTo(bird.position().add(0, 4, 0), 0, 0);
            bird.setOnGround(false); // 挪位置不会改着地，不清掉就当它还站着
            bird.flyTo(bird.position().add(0, 0, 1), 2, false);
            bird.kill(test.getLevel());
            test.assertTrue(bird.act() == BeastAct.NONE && bird.motion() == BirdMotion.FALL,
                    "死在半空就倒毙了：" + bird.act() + " " + bird.motion());
            test.succeedWhen(() -> test.assertTrue(bird.act() == BeastAct.DEATH && bird.getY() < floor + 0.3,
                    "没掉到地上：" + bird.act() + " " + (bird.getY() - floor)));
        });
    }

    @GameTest(maxTicks = 200)
    public void tameBirdFliesFromWhoeverHurtsIt(GameTestHelper test) {
        Bird crane = born(test, "red_crowned_crane", SPOT);
        double floor = crane.getY();
        Villager foe = EntityTypes.VILLAGER.create(test.getLevel(), EntitySpawnReason.COMMAND);
        foe.setNoAi(true);
        foe.snapTo(crane.position().add(1.5, 0, 0), 90, 0);
        test.getLevel().addFreshEntity(foe);
        test.runAfterDelay(SETTLE, () -> {
            crane.hurtServer(test.getLevel(), test.getLevel().damageSources().mobAttack(foe), 0.5F);
            test.assertTrue(crane.alarmed(), "挨了打不慌");
        });
        test.succeedWhen(() -> {
            test.assertTrue(crane.winged() && crane.getY() > floor + 1.5,
                    "没飞走：" + crane.motion() + " " + (crane.getY() - floor));
            test.assertTrue(crane.getTarget() == null, "不还手的鸟盯上了人");
            crane.discard();
            foe.discard();
        });
    }

    @GameTest(maxTicks = 200)
    public void oneCraneDancingSetsOffTheOther(GameTestHelper test) {
        Bird first = born(test, "red_crowned_crane", new BlockPos(2, 2, 2));
        Bird second = born(test, "red_crowned_crane", new BlockPos(5, 2, 5));
        first.removeFreeWill();
        second.removeFreeWill();
        // 两只可能落在两个区块里，后一个区块晚些才走刻；都站稳了再起舞。
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(settled(first) && settled(second),
                        "没站稳：" + state(first) + "；" + state(second)))
                .thenExecute(() -> new BirdHabitGoal(first).perform(BeastAct.DANCE))
                .thenWaitUntil(() -> test.assertTrue(first.act() == BeastAct.DANCE && second.act() == BeastAct.DANCE,
                        "没一起跳：" + state(first) + "；" + state(second)))
                .thenExecute(() -> {
                    first.discard();
                    second.discard();
                })
                .thenSucceed();
    }

    /** 正在长鸣的那只叫完了也跟着跳，不会漏掉。 */
    @GameTest(maxTicks = 200)
    public void aCallingCraneJoinsTheDanceAfterwards(GameTestHelper test) {
        Bird first = born(test, "red_crowned_crane", new BlockPos(2, 2, 2));
        Bird second = born(test, "red_crowned_crane", new BlockPos(5, 2, 5));
        first.removeFreeWill();
        second.removeFreeWill();
        test.startSequence()
                .thenWaitUntil(() -> test.assertTrue(settled(first) && settled(second),
                        "没站稳：" + state(first) + "；" + state(second)))
                .thenExecute(() -> {
                    second.act(BeastAct.CALL);
                    new BirdHabitGoal(first).perform(BeastAct.DANCE);
                })
                .thenExecuteAfter(20, () -> test.assertTrue(second.act() == BeastAct.CALL, "没叫完：" + state(second)))
                .thenWaitUntil(() -> test.assertTrue(first.act() == BeastAct.DANCE && second.act() == BeastAct.DANCE,
                        "没一起跳：" + state(first) + "；" + state(second)))
                .thenExecute(() -> {
                    first.discard();
                    second.discard();
                })
                .thenSucceed();
    }

    private static boolean settled(Bird bird) {
        return bird.tickCount >= SETTLE && bird.onGround() && !bird.busy();
    }

    private static String state(Bird bird) {
        return bird.act() + " " + bird.motion() + " 走了 " + bird.tickCount + " 刻，着地 " + bird.onGround()
                + "，受惊 " + bird.alarmed() + "，血 " + bird.getHealth() + "，在 " + bird.position()
                + (bird.isRemoved() ? "，已经没了" : "");
    }

    @GameTest
    public void aimedPartFollowsTheFoldedWings(GameTestHelper test) {
        Bird bird = born(test);
        bird.setNoAi(true);
        bird.snapTo(bird.position(), 0, 0);
        bird.setYBodyRot(0);
        bird.setYHeadRot(0);
        aim(test, bird, "body/body", new Vec(0, 0, 1), "body");
        aim(test, bird, "left_wing/l_wing_fore", new Vec(1, 0, 0), "left_wing");
        aim(test, bird, "right_wing/r_wing_fore", new Vec(-1, 0, 0), "right_wing");
        aim(test, bird, "head/head", new Vec(0, 1, 0), "head");
        aim(test, bird, "talons/l_leg_foot", new Vec(1, 0, 0), "talons");
        bird.discard();
        test.succeed();
    }

    /** 从 from 那边对着这个箱子此刻的中心打，伤的该是 part。 */
    private static void aim(GameTestHelper test, Bird bird, String id, Vec from, String part) {
        PartBox box = bird.partHitboxes().boxes().stream().filter(each -> each.id().equals(id)).findFirst()
                .orElseThrow();
        Vec at = bird.partPose().of(id).apply(box.center());
        Vec3 target = bird.position().add(at.x(), at.y(), at.z());
        var player = test.makeMockServerPlayerInLevel();
        Vec3 eye = target.add(from.x() * 2, from.y() * 2, from.z() * 2);
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target);
        ProjectileUtil.getHitResultOnViewVector(player, entity -> entity == bird, 3);
        var struck = VanillaDamageFabric.aimedPart(bird, test.getLevel().damageSources().playerAttack(player));
        player.discard();
        test.assertTrue(struck.equals(Optional.of(part)), "对着 " + id + " 打到了 " + struck);
    }

    private static Bird born(GameTestHelper test) {
        return born(test, "eagle", SPOT);
    }

    private static Bird born(GameTestHelper test, String id, BlockPos spot) {
        var species = BeastSpecies.of("meridian_wild_beasts:" + id).orElseThrow();
        Ground.lay(test);
        LivingEntity beast = WildBeastEntities.type(species).create(test.getLevel(), EntitySpawnReason.COMMAND);
        beast.snapTo(Vec3.atBottomCenterOf(test.absolutePos(spot)), 0, 0);
        HumanoidSpeciesBirths.birth(beast, HumanoidTier.MORTAL);
        // 随机的一声鸣叫会占住身子，起跳、起舞就轮不上；要叫的用例自己让它叫。
        ((Bird) beast).ambientSoundTime = -10_000;
        test.getLevel().addFreshEntity(beast);
        return (Bird) beast;
    }
}
