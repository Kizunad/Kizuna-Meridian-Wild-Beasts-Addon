package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** 找落点绝不在主线程上等区块：不管别的玩家离得多远，视线中间缺了哪一块。 */
public final class BeastSpawnerChunksGameTest {
    /** 离所有场地和别的用例都远，附近不会有别人。 */
    private static final BlockPos CAMP = new BlockPos(-2_345_672, 0, 1_234_568);
    private static final BlockPos GAP = CAMP.offset(0, 0, 40_000);
    private static final int CAMP_CHUNKS = 7;
    private static final int AWAY = 3000;
    /** 两头各让开这么远：营地自己载入的，和远处玩家身边的，都不算数。 */
    private static final int ENDS = 400;
    private static final int LANE = 96;
    private static final int ROUNDS = 60;
    private static final long SLOWEST_MILLIS = 1000;
    private static final int EYES = 60;

    @GameTest(maxTicks = 1200)
    public void aPlayerFarAwayNeverMakesTheSpawnerLoadChunks(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        camp(level, true);
        test.startSequence().thenWaitUntil(() -> test.assertTrue(campReady(level), "营地还没载入完")).thenExecute(() -> {
            ServerPlayer near = test.makeMockServerPlayerInLevel();
            ServerPlayer far = test.makeMockServerPlayerInLevel();
            try {
                stand(level, near, CAMP, 0);
                // 朝着营地看，视线一路穿过中间没载入的地方。
                far.snapTo(CAMP.getX() + AWAY, near.getY() + EYES, CAMP.getZ(), 90, 0);
                far.setYHeadRot(90);
                test.assertTrue(level.players().contains(far) && !far.isSpectator(), "远处的玩家不在这个维度里");
                test.assertTrue(loadedBetween(level) == 0, "还没找落点，中间就载入了 " + loadedBetween(level) + " 块");
                var spawner = new BeastSpawner();
                int found = 0;
                long slowest = 0;
                for (int i = 0; i < ROUNDS; i++) {
                    long start = System.nanoTime();
                    found += spawner.find(level, near).isPresent() ? 1 : 0;
                    slowest = Math.max(slowest, System.nanoTime() - start);
                }
                test.assertTrue(loadedBetween(level) == 0, "找落点载入了 " + loadedBetween(level) + " 块区块");
                test.assertTrue(TimeUnit.NANOSECONDS.toMillis(slowest) < SLOWEST_MILLIS,
                        "最慢一轮 " + TimeUnit.NANOSECONDS.toMillis(slowest) + " 毫秒");
                // 一处都没找着就等于没走到看人那一步。
                test.assertTrue(found > 0, ROUNDS + " 轮一处落点都没找着");
            } finally {
                leave(level, near);
                leave(level, far);
                camp(level, false);
            }
        }).thenSucceed();
    }

    @GameTest
    public void aGapInTheLineOfSightIsNotLoaded(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var viewer = EntityTypes.VILLAGER.create(level, EntitySpawnReason.LOAD);
        viewer.snapTo(GAP.getX(), EYES, GAP.getZ(), 0, 0);
        viewer.setYHeadRot(0);
        // 在看得见的距离以内，只差中间没载入。
        Vec3 point = viewer.getEyePosition().add(0, 0, BeastSpawner.SIGHT_RANGE - 8);
        test.assertTrue(!BeastSpawner.sees(viewer, point), "中间没载入还算看得见");
        for (int away = 0; away < BeastSpawner.SIGHT_RANGE; away += SectionPos.SECTION_SIZE) {
            test.assertTrue(!present(level, GAP.getX(), GAP.getZ() + away), "视线把 " + away + " 格外的区块载入了");
        }
        test.assertTrue(!BeastSpawner.settled(level, GAP), "没载入的地方算成了能落脚");
        test.assertTrue(!BeastSpawner.inhabited(level, GAP), "没载入的地方算成了有人住");
        test.assertTrue(!present(level, GAP.getX(), GAP.getZ()), "查落点把区块载入了");
        test.succeed();
    }

    private static void camp(ServerLevel level, boolean forced) {
        int x = SectionPos.blockToSectionCoord(CAMP.getX());
        int z = SectionPos.blockToSectionCoord(CAMP.getZ());
        for (int dx = -CAMP_CHUNKS; dx <= CAMP_CHUNKS; dx++) {
            for (int dz = -CAMP_CHUNKS; dz <= CAMP_CHUNKS; dz++) {
                level.setChunkForced(x + dx, z + dz, forced);
            }
        }
    }

    private static boolean campReady(ServerLevel level) {
        for (int dx = -BeastSpawner.FARTHEST; dx <= BeastSpawner.FARTHEST; dx += SectionPos.SECTION_SIZE) {
            for (int dz = -BeastSpawner.FARTHEST; dz <= BeastSpawner.FARTHEST; dz += SectionPos.SECTION_SIZE) {
                var column = CAMP.offset(dx, 0, dz);
                if (!BeastSpawner.settled(level, column) || !level.isPositionEntityTicking(column)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int loadedBetween(ServerLevel level) {
        int loaded = 0;
        for (int dx = ENDS; dx <= AWAY - ENDS; dx += SectionPos.SECTION_SIZE) {
            for (int dz = -LANE; dz <= LANE; dz += SectionPos.SECTION_SIZE) {
                loaded += present(level, CAMP.getX() + dx, CAMP.getZ() + dz) ? 1 : 0;
            }
        }
        return loaded;
    }

    private static boolean present(ServerLevel level, int x, int z) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(x),
                SectionPos.blockToSectionCoord(z)) != null;
    }

    private static void stand(ServerLevel level, ServerPlayer player, BlockPos column, float yaw) {
        var ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        player.snapTo(Vec3.atBottomCenterOf(ground), yaw, 0);
        player.setYHeadRot(yaw);
    }

    private static void leave(ServerLevel level, ServerPlayer player) {
        level.getServer().getPlayerList().remove(player);
    }
}
