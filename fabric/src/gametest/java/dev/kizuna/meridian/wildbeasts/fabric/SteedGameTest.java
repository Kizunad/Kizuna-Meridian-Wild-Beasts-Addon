package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.List;
import java.util.SplittableRandom;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** 坐骑：鞍具配不配、存不存；没鞍骑不上；三档跟着骑手的键走，跑乏了慢下来；人坐在鞍上。 */
public final class SteedGameTest {
    private static final int SETTLE = 5;
    private static final Input STILL = Input.EMPTY;
    private static final Input AHEAD = new Input(true, false, false, false, false, false, false);
    private static final Input HARD = new Input(true, false, false, false, false, false, true);

    @GameTest
    public void tackMustFitAndIsSaved(GameTestHelper test) {
        var warhorse = steed(test, "junma");
        test.assertTrue(warhorse.dress(List.of("barding", "nonsense")).equals(List.of("barding")), "军马该只收下战马甲");
        test.assertTrue(steed(test, "nag").dress(List.of("barding")).isEmpty(), "驽马不该穿得上战马甲");
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        warhorse.saveWithoutId(output);
        var loaded = steed(test, "junma");
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(), output.buildResult()));
        test.assertTrue(loaded.tack().equals(List.of("barding")), "读回来的鞍具不对：" + loaded.tack());
        test.succeed();
    }

    @GameTest
    public void onlyATackedSteedCarriesARider(GameTestHelper test) {
        var steed = steed(test, "chitu");
        var player = test.makeMockServerPlayerInLevel();
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getVehicle() == null, "光背的马骑上去了");
        steed.dress(List.of("official"));
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getVehicle() == steed && steed.getControllingPassenger() == player, "上了鞍还骑不上");
        steed.dress(List.of());
        test.assertTrue(player.getVehicle() == null, "卸了鞍人还在马上");
        player.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 200)
    public void paceFollowsTheRider(GameTestHelper test) {
        var steed = steed(test, "chitu");
        var player = mounted(test, steed);
        player.setLastClientInput(AHEAD);
        test.runAfterDelay(SETTLE, () -> test.assertTrue(steed.pace() == Steed.Pace.WALK, "起步不是走：" + steed.pace()));
        test.runAfterDelay(40, () -> {
            test.assertTrue(steed.pace() == Steed.Pace.TROT, "走了两秒没换小跑：" + steed.pace());
            player.setLastClientInput(HARD);
        });
        test.runAfterDelay(50, () -> {
            test.assertTrue(steed.pace() == Steed.Pace.RUN, "按着疾跑没奔起来：" + steed.pace());
            player.setLastClientInput(STILL);
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(steed.pace() == Steed.Pace.WALK, "松了键还没慢下来：" + steed.pace());
            player.discard();
            test.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void aSpentSteedWalksUntilRested(GameTestHelper test) {
        var steed = steed(test, "nag");
        double breath = steed.species().mount().orElseThrow().breath();
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        steed.dress(List.of("plain"));
        steed.saveWithoutId(output);
        output.putDouble("Spent", breath - 1);
        steed.load(TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(), output.buildResult()));
        var player = mounted(test, steed);
        player.setLastClientInput(HARD);
        test.runAfterDelay(10, () -> test.assertTrue(steed.pace() == Steed.Pace.RUN, "还有气力却不肯奔"));
        test.runAfterDelay(40, () -> {
            test.assertTrue(steed.winded() && steed.pace() == Steed.Pace.WALK, "气力尽了还在跑：" + steed.pace());
            player.setLastClientInput(STILL);
        });
        // 站着歇，一秒回半秒的气力；歇够四成以前不肯再快。
        test.runAfterDelay(140, () -> {
            test.assertTrue(steed.winded(), "歇了五秒就缓过来了");
            player.discard();
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void theRiderSitsOnTheSaddleAndRisesWithIt(GameTestHelper test) {
        var steed = steed(test, "chitu");
        var player = mounted(test, steed);
        double seat = steed.species().mount().orElseThrow().seat().y();
        var still = new Vec3[1];
        test.runAfterDelay(SETTLE, () -> {
            still[0] = steed.getPassengerRidingPosition(player).subtract(steed.position());
            test.assertTrue(Math.abs(still[0].y - seat * steed.getScale()) < 1e-3, "没坐在鞍面上：" + still[0].y);
            steed.setOnGround(true); // 骑着的马由骑手那端走，着没着地是客户端报上来的；假玩家不报
            steed.handleStartJump(100);
            test.assertTrue(steed.act() == BeastAct.REAR, "站着按跳没有扬蹄：" + steed.act());
        });
        // 马背立起来六十度，鞍主要是往后仰，只高一点点，所以量离开原处多远，不量高度。
        double[] far = new double[1];
        test.onEachTick(() -> {
            if (still[0] != null) {
                far[0] = Math.max(far[0], steed.getPassengerRidingPosition(player).subtract(steed.position()).distanceTo(still[0]));
            }
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(far[0] > 0.5, "扬蹄时人没跟着马背走，最远只离开 " + far[0] + " 格");
            player.discard();
            test.succeed();
        });
    }

    @GameTest
    public void jumpingWhileMovingDoesNotRear(GameTestHelper test) {
        var steed = steed(test, "chitu");
        var player = mounted(test, steed);
        player.setLastClientInput(AHEAD);
        steed.setOnGround(true);
        steed.handleStartJump(100);
        test.assertTrue(steed.act() == BeastAct.NONE, "跑着按跳扬了蹄");
        player.discard();
        test.succeed();
    }

    @GameTest
    public void aGrazingSteedLiftsItsHeadForTheRider(GameTestHelper test) {
        var steed = steed(test, "chitu");
        steed.act(BeastAct.GRAZE);
        steed.setOnGround(true);
        var player = mounted(test, steed);
        player.zza = 1;
        test.assertTrue(steed.getRiddenInput(player, Vec3.ZERO).z > 0, "低着头吃草就不听骑手的");
        test.runAfterDelay(SETTLE, () -> {
            test.assertTrue(steed.act() == BeastAct.NONE, "骑上去了还在吃草：" + steed.act());
            player.discard();
            test.succeed();
        });
    }

    @GameTest
    public void everyHorseCarriesAndTheFoalDoesNot(GameTestHelper test) {
        var horses = BeastSpecies.values().stream().filter(species -> species.kin().equals("horse")).toList();
        test.assertTrue(horses.size() == 26, "马该有 26 种，有 " + horses.size());
        for (var species : horses) {
            test.assertTrue(species.mount().isPresent() != species.id().equals("foal"), species.id() + " 骑不骑得写错了");
        }
        test.succeed();
    }

    @GameTest
    public void aWildHerdHasOneStallion(GameTestHelper test) {
        var herd = BeastSpawner.spawnGroup(test.getLevel(), test.absolutePos(new BlockPos(3, 1, 3)), species("yema_mu"),
                WildBeastConfig.load(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
                        .resolve(WildBeastConfig.FILE)), new SplittableRandom(3));
        long mares = herd.stream().filter(beast -> beast.species().id().equals("yema_mu")).count();
        long stallions = herd.stream().filter(beast -> beast.species().id().equals("yema_tou")).count();
        herd.forEach(WildBeast::discard);
        test.assertTrue(mares >= 2 && mares <= 3 && stallions == 1, "母马 " + mares + "，头马 " + stallions);
        test.succeed();
    }

    private static BeastSpecies species(String id) {
        return BeastSpecies.of(WildBeastContent.NAMESPACE + ":" + id).orElseThrow();
    }

    /** 铺好地再放马，不让它先掉一截。 */
    private static Steed steed(GameTestHelper test, String id) {
        for (int x = 1; x <= 6; x++) {
            for (int z = 1; z <= 6; z++) {
                test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        var steed = (Steed) WildBeastEntities.type(species(id)).create(test.getLevel(), EntitySpawnReason.COMMAND);
        steed.snapTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 1, 3))), 0, 0);
        test.getLevel().addFreshEntity(steed);
        return steed;
    }

    private static ServerPlayer mounted(GameTestHelper test, Steed steed) {
        if (steed.tack().isEmpty()) {
            steed.dress(List.of("plain"));
        }
        var player = test.makeMockServerPlayerInLevel();
        test.assertTrue(player.startRiding(steed), "骑不上去");
        return player;
    }
}
