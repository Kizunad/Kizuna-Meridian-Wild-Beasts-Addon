package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.human.server.HumanBirth;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.technique.fabric.TechniqueScrollItems;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.nio.file.Files;
import java.util.EnumMap;
import java.util.SplittableRandom;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** 山狼有身体、按档出生、存档、刷怪蛋、出生几率。 */
public final class MountainWolfBodyGameTest {
    private static final BlockPos SPOT = new BlockPos(3, 2, 3);
    private static final BeastSpecies WOLF = BeastSpecies.MOUNTAIN_WOLF;

    @GameTest
    public void eachTierIsBornInItsOwnAgeRange(GameTestHelper test) {
        for (var tier : HumanoidTier.values()) {
            var wolf = commanded(test, tier);
            var body = body(wolf);
            test.assertTrue(body.getTemplate().getId().equals(WOLF.qualifiedId()), "模板不对：" + body.getTemplate());
            test.assertTrue(HumanoidTier.of(body) == tier, "档不对：要 " + tier + "，得 " + HumanoidTier.of(body));
            var years = WOLF.years(WildBeastsFabric.rank(tier));
            double age = body.getVitality().getAgeSeconds() / HumanBirth.SECONDS_PER_YEAR;
            test.assertTrue(age >= years.low() && age <= years.high(), tier + " 的年岁不对：" + age);
            wolf.discard();
        }
        test.succeed();
    }

    @GameTest
    public void bodySurvivesSaveAndLoad(GameTestHelper test) {
        var wolf = commanded(test, HumanoidTier.TRUE_QI);
        var before = body(wolf);
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, wolf.registryAccess());
        wolf.saveWithoutId(out);
        var saved = out.buildResult();
        wolf.discard();
        var copy = WildBeastEntities.mountainWolf().create(test.getLevel(), EntitySpawnReason.LOAD);
        copy.load(TagValueInput.create(ProblemReporter.DISCARDING, copy.registryAccess(), saved));
        test.getLevel().addFreshEntity(copy);
        var after = body(copy);
        test.assertTrue(after.getId().equals(before.getId()) && after.getRealm() == before.getRealm()
                && after.getStructure().equals(before.getStructure()), "读档后身体变了");
        copy.discard();
        test.succeed();
    }

    @GameTest
    public void spawnEggAndSummonWork(GameTestHelper test) {
        var egg = new ItemStack(WildBeastEntities.mountainWolfEgg());
        test.assertTrue(SpawnEggItem.getType(egg) == WildBeastEntities.mountainWolf(), "刷怪蛋生的不是山狼");
        var pos = Vec3.atCenterOf(test.absolutePos(SPOT));
        var server = test.getLevel().getServer();
        var source = server.createCommandSourceStack().withLevel(test.getLevel()).withPosition(pos);
        server.getCommands().performPrefixedCommand(source, "summon " + WOLF.qualifiedId() + " ~ ~ ~");
        var summoned = test.getEntities(WildBeastEntities.mountainWolf());
        test.assertTrue(summoned.size() == 1, "/summon 生出 " + summoned.size() + " 只");
        test.assertTrue(VanillaDamageFabric.inspectBody(summoned.getFirst()).isPresent(), "/summon 的山狼没有身体");
        summoned.getFirst().discard();
        test.succeed();
    }

    @GameTest
    public void naturalTiersFollowTheConfiguredChances(GameTestHelper test) throws Exception {
        var file = Files.createTempFile("wild-beasts-", ".toml");
        try {
            Files.delete(file);
            var defaults = WildBeastConfig.load(file);
            var counts = new EnumMap<HumanoidTier, Integer>(HumanoidTier.class);
            var random = new SplittableRandom(3);
            for (int i = 0; i < 10000; i++) {
                counts.merge(WildBeastsFabric.naturalTier(defaults, random), 1, Integer::sum);
            }
            test.assertTrue(Math.abs(counts.get(HumanoidTier.WANDERING_QI) - 1100) < 150
                    && Math.abs(counts.get(HumanoidTier.TRUE_QI) - 100) < 50, "一万只里各档的数不对：" + counts);
            for (String bad : new String[] {"tiger = true\n", "true_qi_chance = 2\n",
                    "true_qi_chance = 0.6\nwandering_qi_chance = 0.6\n"}) {
                Files.writeString(file, bad);
                boolean rejected = false;
                try {
                    WildBeastConfig.load(file);
                } catch (IllegalArgumentException expected) {
                    rejected = true;
                }
                test.assertTrue(rejected, "坏配置没报错：" + bad);
            }
        } finally {
            Files.deleteIfExists(file);
        }
        test.succeed();
    }

    static MountainWolf commanded(GameTestHelper test, HumanoidTier tier) {
        var output = new Feedback();
        var world = test.getLevel();
        var source = world.getServer().createCommandSourceStack().withLevel(world)
                .withPosition(Vec3.atCenterOf(test.absolutePos(SPOT))).withSource(output);
        world.getServer().getCommands().performPrefixedCommand(source,
                "meridian humanoid spawn " + WOLF.qualifiedId() + " " + tier.id());
        int colon = output.message.lastIndexOf('：');
        test.assertTrue(colon >= 0, "生成命令没回显实体：" + output.message);
        return (MountainWolf) world.getEntity(UUID.fromString(output.message.substring(colon + 1)));
    }

    static BodySnapshot body(LivingEntity entity) {
        return VanillaDamageFabric.inspectBody(entity).orElseThrow();
    }

    private static final class Feedback implements CommandSource {
        String message = "";
        public void sendSystemMessage(Component text) { message = text.getString(); }
        public boolean acceptsSuccess() { return true; }
        public boolean acceptsFailure() { return true; }
        public boolean shouldInformAdmins() { return false; }
    }

    /** 野兽的天性不是功法书：没有卷轴物品，创造栏里拿不到，也不会掉。 */
    @GameTest
    public void instinctsAreNotScrolls(GameTestHelper helper) {
        var scrolls = TechniqueScrollItems.scrolls().keySet().stream()
                .filter(id -> id.getNamespace().equals("meridian_wild_beasts")).toList();
        helper.assertTrue(scrolls.isEmpty(), "野兽的天性成了卷轴：" + scrolls);
        helper.succeed();
    }
}
