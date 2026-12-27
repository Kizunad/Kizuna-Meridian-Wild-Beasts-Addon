package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/**
 * 测试场地的地面。空场地的地在相对 y=0，活物摆在 y=2 会先掉下去两格，不会动的猎物却留在半空，
 * 两边就够不着了；鸟掉下来还会自己张翅。铺一层石头，大家都站在 y=2。
 */
final class Ground {
    private static final int SIZE = 8;
    private static final int LAYER = 1;

    private Ground() { }

    static void lay(GameTestHelper test) {
        if (test.getBlockState(new BlockPos(0, LAYER, 0)).is(Blocks.STONE)) {
            return;
        }
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                test.setBlock(new BlockPos(x, LAYER, z), Blocks.STONE);
            }
        }
    }

    /** 起这一手；不收就把功法库给的理由写进失败信息。 */
    static void cast(GameTestHelper test, LivingEntity beast, LivingEntity target, String technique) {
        if (BeastCasts.tryCast(beast, target, List.of(technique)).isEmpty()) {
            throw test.assertionException(technique + " 放不出来：" + refusal(beast, target, technique));
        }
    }

    static String refusal(LivingEntity beast, LivingEntity target, String technique) {
        return BeastCasts.ask(beast, target, technique).map(outcome -> outcome.getFailure() + " " + outcome.getReason())
                .orElse("没有身体或没有这一式") + "，相距 " + beast.distanceTo(target) + "，着地 " + beast.onGround();
    }
}
