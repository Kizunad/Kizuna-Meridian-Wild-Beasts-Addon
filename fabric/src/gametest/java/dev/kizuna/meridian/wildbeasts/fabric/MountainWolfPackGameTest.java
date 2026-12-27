package dev.kizuna.meridian.wildbeasts.fabric;

import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.body;
import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.commanded;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WolfMoves;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** 山狼成群出来、群散、不在人眼前出、按档掉东西、图鉴登记。 */
public final class MountainWolfPackGameTest {
    private static final BlockPos SPOT = new BlockPos(3, 2, 3);
    private static final int SETTLE = 5;

    @GameTest
    public void aPackHasOneOldestLeaderAndAtMostOneMaster(GameTestHelper test) throws Exception {
        // 全抽真炁，专看「最多一只」。
        var config = config("true_qi_chance = 1.0\nwandering_qi_chance = 0.0\n");
        var herd = BeastSpecies.MOUNTAIN_WOLF.herd();
        var pack = BeastSpawner.spawnPack(test.getLevel(), test.absolutePos(SPOT), config, new SplittableRandom(7));
        test.assertTrue(pack.size() >= herd.least() && pack.size() <= herd.most(),
                "一群有 " + pack.size() + " 只");
        var masters = pack.stream().filter(wolf -> HumanoidTier.of(body(wolf)) == HumanoidTier.TRUE_QI).toList();
        test.assertTrue(masters.size() == 1, "真炁的有 " + masters.size() + " 只");
        for (var wolf : pack) {
            test.assertTrue(wolf.pack().leader().equals(masters.getFirst().getUUID()) && wolf.pack().born() == pack.size(),
                    "领头的不是年岁最大的那只：" + wolf.pack());
            test.assertTrue(BeastCasts.known(wolf).contains(WolfMoves.POUNCE), "自己出来的狼不会扑");
        }
        pack.forEach(MountainWolf::discard);
        test.succeed();
    }

    @GameTest
    public void packMembershipSurvivesSaveAndLoad(GameTestHelper test) throws Exception {
        var pack = BeastSpawner.spawnPack(test.getLevel(), test.absolutePos(SPOT), config(""), new SplittableRandom(1));
        var wolf = pack.getLast();
        var membership = wolf.pack();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, wolf.registryAccess());
        wolf.saveWithoutId(out);
        var saved = out.buildResult();
        pack.forEach(MountainWolf::discard);
        var copy = WildBeastEntities.mountainWolf().create(test.getLevel(), EntitySpawnReason.LOAD);
        copy.load(TagValueInput.create(ProblemReporter.DISCARDING, copy.registryAccess(), saved));
        test.assertTrue(membership.equals(copy.pack()), "读档后群变了：" + copy.pack());
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void thePackScattersWhenTheLeaderDies(GameTestHelper test) throws Exception {
        var pack = BeastSpawner.spawnPack(test.getLevel(), test.absolutePos(SPOT), config(""), new SplittableRandom(3));
        pack.forEach(wolf -> wolf.setNoAi(true));
        Villager prey = test.spawn(EntityTypes.VILLAGER, new BlockPos(6, 2, 6));
        prey.setNoAi(true);
        var leader = pack.stream().filter(wolf -> wolf.getUUID().equals(wolf.pack().leader())).findFirst().orElseThrow();
        test.runAfterDelay(SETTLE, () -> {
            pack.forEach(wolf -> wolf.setTarget(prey));
            leader.kill(test.getLevel());
        });
        test.runAfterDelay(SETTLE * 2, () -> {
            test.assertTrue(!leader.isAlive(), "头狼没死");
            for (var wolf : pack) {
                test.assertTrue(wolf == leader || wolf.cowed() && wolf.getTarget() == null, "头狼死了还有不散的");
            }
            pack.forEach(MountainWolf::discard);
            test.succeed();
        });
    }

    @GameTest
    public void halfThePackGoneAlsoBreaksIt(GameTestHelper test) {
        var leader = UUID.randomUUID();
        var pack = new BeastPack(UUID.randomUUID(), leader, 5);
        var other = UUID.randomUUID();
        test.assertTrue(pack.breaks(leader, 4), "头狼死了没散");
        test.assertTrue(!pack.breaks(other, 3), "才折两只就散了");
        test.assertTrue(pack.breaks(other, 2), "折了一半还没散");
        test.succeed();
    }

    @GameTest
    public void nobodyMaySeeWhereAPackAppears(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var viewer = commanded(test, HumanoidTier.MORTAL);
        viewer.setNoAi(true);
        viewer.snapTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 1))), 0, 0);
        viewer.setYHeadRot(0);
        Vec3 ahead = Vec3.atCenterOf(test.absolutePos(new BlockPos(3, 2, 6)));
        test.assertTrue(BeastSpawner.sees(viewer, ahead), "正前方没遮挡却算看不见");
        for (int y = 1; y <= 5; y++) {
            for (int x = 1; x <= 5; x++) {
                test.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
            }
        }
        test.assertTrue(!BeastSpawner.sees(viewer, ahead), "隔着墙还算看得见");
        for (int y = 1; y <= 5; y++) {
            for (int x = 1; x <= 5; x++) {
                test.setBlock(new BlockPos(x, y, 4), Blocks.AIR);
            }
        }
        viewer.snapTo(viewer.position(), 180, 0);
        viewer.setYHeadRot(180);
        test.assertTrue(!BeastSpawner.sees(viewer, ahead), "背对着还算看得见");
        viewer.discard();
        var random = new SplittableRandom(11);
        for (int i = 0; i < 2000; i++) {
            double distance = Math.sqrt(BeastSpawner.around(BlockPos.ZERO, random).distSqr(BlockPos.ZERO));
            test.assertTrue(distance >= BeastSpawner.NEAREST && distance <= BeastSpawner.FARTHEST,
                    "落点离玩家 " + distance + " 格");
        }
        test.assertTrue(level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.TAIGA)
                .is(BeastSpawner.biomes(BeastSpecies.MOUNTAIN_WOLF)), "针叶林不出山狼");
        test.assertTrue(!level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.DESERT)
                .is(BeastSpawner.biomes(BeastSpecies.MOUNTAIN_WOLF)), "沙漠也出山狼");
        test.succeed();
    }

    @GameTest
    public void bedsKeepPacksAway(GameTestHelper test) {
        var bed = new BlockPos(3, 2, 3);
        test.setBlock(bed, Blocks.BELL);
        test.assertTrue(BeastSpawner.inhabited(test.getLevel(), test.absolutePos(new BlockPos(6, 2, 6))),
                "村钟旁边还算没人住");
        test.setBlock(bed, Blocks.AIR);
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void eachTierDropsItsOwnThings(GameTestHelper test) {
        Map<HumanoidTier, Set<String>> always = Map.of(HumanoidTier.MORTAL, Set.of(),
                HumanoidTier.WANDERING_QI, Set.of("wolf_pelt"),
                HumanoidTier.TRUE_QI, Set.of("wolf_pelt", "wolf_fang", "leader_wolf_fang"));
        var dropped = new HashMap<HumanoidTier, Set<String>>();
        for (var tier : HumanoidTier.values()) {
            commanded(test, tier).kill(test.getLevel());
            var names = new HashSet<String>();
            for (var item : test.getEntities(EntityTypes.ITEM)) {
                var id = BuiltInRegistries.ITEM.getKey(((ItemEntity) item).getItem().getItem());
                if (id.getNamespace().equals("meridian_wild_beasts")) {
                    names.add(id.getPath());
                }
                item.discard();
            }
            dropped.put(tier, names);
        }
        always.forEach((tier, wanted) -> test.assertTrue(dropped.get(tier).containsAll(wanted)
                && !dropped.get(tier).isEmpty(), "各档掉的不对：" + dropped));
        test.assertTrue(!dropped.get(HumanoidTier.MORTAL).contains("leader_wolf_fang")
                && !dropped.get(HumanoidTier.WANDERING_QI).contains("leader_wolf_fang"), "低档掉了头狼长牙：" + dropped);
        test.succeed();
    }

    @GameTest
    public void theGuideIsInThePauseMenu(GameTestHelper test) {
        var dialogs = test.getLevel().registryAccess().lookupOrThrow(Registries.DIALOG);
        var guide = dialogs.get(Identifier.parse("meridian_wild_beasts:beast_guide")).orElseThrow();
        test.assertTrue(guide.is(TagKey.create(Registries.DIALOG,
                Identifier.withDefaultNamespace("pause_screen_additions"))), "图鉴没进暂停菜单");
        test.assertTrue(WildBeastItems.all().size() == WildBeastItems.NAMES.size(), "掉落物没登记全");
        test.succeed();
    }

    private static WildBeastConfig config(String text) throws Exception {
        var file = Files.createTempFile("wild-beasts-pack-", ".toml");
        try {
            Files.writeString(file, text);
            return WildBeastConfig.load(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
