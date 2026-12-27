package dev.kizuna.meridian.wildbeasts.fabric;

import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.commanded;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.wildbeasts.server.WolfMoves;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 山狼会哪些招、真的扑上去咬、叫得动同伴、怕火、和平难度不打人。 */
public final class MountainWolfHuntGameTest {
    private static final BlockPos PREY = new BlockPos(6, 2, 6);
    private static final int SETTLE = 10;

    @GameTest
    public void unopenedWolvesBiteAndOpenedSpinesHowl(GameTestHelper test) {
        var mortal = commanded(test, HumanoidTier.MORTAL);
        test.assertTrue(BeastCasts.known(mortal).equals(Set.of(WolfMoves.POUNCE, WolfMoves.REND)),
                "凡兽会的招不对：" + BeastCasts.known(mortal));
        var opened = commanded(test, HumanoidTier.TRUE_QI);
        test.assertTrue(BeastCasts.known(opened).equals(Set.copyOf(WolfMoves.PRIORITY)),
                "全开的会的招不对：" + BeastCasts.known(opened));
        mortal.discard();
        opened.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 300)
    public void aHuntingWolfReallyBites(GameTestHelper test) {
        var wolf = commanded(test, HumanoidTier.MORTAL);
        var prey = prey(test);
        float whole = prey.getHealth();
        var acts = new HashSet<BeastAct>();
        test.onEachTick(() -> acts.add(wolf.act()));
        test.runAfterDelay(SETTLE, () -> wolf.setTarget(prey));
        test.succeedWhen(() -> {
            test.assertTrue(prey.getHealth() < whole, "一口也没咬着，做过的动作 " + acts);
            test.assertTrue(acts.contains(BeastAct.POUNCE) || acts.contains(BeastAct.REND), "掉了血却没出招：" + acts);
        });
    }

    @GameTest(maxTicks = 100)
    public void aPounceThatMissesLandsAndAnInterruptedMoveStops(GameTestHelper test) {
        var wolf = still(commanded(test, HumanoidTier.MORTAL));
        var prey = prey(test);
        test.runAfterDelay(SETTLE, () -> {
            wolf.setOnGround(true);
            Ground.cast(test, wolf, prey, WolfMoves.POUNCE);
        });
        test.runAfterDelay(SETTLE + 5, () -> {
            test.assertTrue(wolf.act() == BeastAct.POUNCE, "起了式却在做 " + wolf.act());
            // 对方挪开了。
            prey.setPos(prey.position().add(0, 30, 0));
        });
        test.runAfterDelay(SETTLE + 24, () -> {
            test.assertTrue(wolf.act() == BeastAct.LAND, "扑空了没做落地收势：" + wolf.act());
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void howlSetsIdlePackmatesOnTheTarget(GameTestHelper test) {
        var leader = still(commanded(test, HumanoidTier.TRUE_QI));
        var mate = still(commanded(test, HumanoidTier.MORTAL));
        var prey = prey(test);
        test.runAfterDelay(SETTLE, () -> {
            leader.setOnGround(true);
            leader.setTarget(prey);
            Ground.cast(test, leader, prey, WolfMoves.HOWL);
        });
        test.runAfterDelay(SETTLE + 20, () -> test.assertTrue(mate.getTarget() == null, "还没嚎完同伴就动了"));
        test.runAfterDelay(SETTLE + 40, () -> {
            test.assertTrue(leader.act() == BeastAct.HOWL, "嚎的时候在做 " + leader.act());
            test.assertTrue(mate.getTarget() == prey, "同伴没跟上");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void aSniffingWolfLooksUpAtATarget(GameTestHelper test) {
        var wolf = still(commanded(test, HumanoidTier.MORTAL));
        var prey = prey(test);
        test.runAfterDelay(SETTLE, () -> wolf.act(BeastAct.SNIFF));
        test.runAfterDelay(SETTLE + 5, () -> {
            test.assertTrue(wolf.act() == BeastAct.SNIFF && !wolf.busy(), "没在嗅，或者嗅着就出不了招：" + wolf.act());
            wolf.setTarget(prey);
        });
        test.runAfterDelay(SETTLE + 8, () -> {
            test.assertTrue(wolf.act() != BeastAct.SNIFF, "盯上人了还低着头");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void wolvesBackOffFromTorchlight(GameTestHelper test) {
        var wolf = commanded(test, HumanoidTier.MORTAL);
        var prey = prey(test);
        test.setBlock(PREY.west(), Blocks.TORCH);
        test.assertTrue(FireFear.nearFire(prey), "旁边的火把没认出来");
        wolf.setTarget(prey);
        test.runAfterDelay(45, () -> {
            test.assertTrue(wolf.getTarget() == null && wolf.cowed(), "守着火把还敢上：" + wolf.getTarget());
            test.succeed();
        });
    }

    @GameTest
    public void peacefulWolvesAttackNobody(GameTestHelper test) {
        var wolf = commanded(test, HumanoidTier.MORTAL);
        var prey = prey(test);
        var server = test.getLevel().getServer();
        Difficulty before = test.getLevel().getDifficulty();
        try {
            // 同一刻里改完就改回来，别的测试看不到。
            server.setDifficulty(Difficulty.PEACEFUL, true);
            test.assertTrue(!wolf.canAttack(prey), "和平难度还能打人");
        } finally {
            server.setDifficulty(before, true);
        }
        test.assertTrue(wolf.canAttack(prey), "平常难度却打不了");
        test.succeed();
    }

    private static Villager prey(GameTestHelper test) {
        Ground.lay(test);
        var prey = test.spawn(EntityTypes.VILLAGER, PREY);
        prey.setNoAi(true);
        return prey;
    }

    private static MountainWolf still(MountainWolf wolf) {
        wolf.setNoAi(true);
        wolf.setDeltaMovement(Vec3.ZERO);
        return wolf;
    }
}
