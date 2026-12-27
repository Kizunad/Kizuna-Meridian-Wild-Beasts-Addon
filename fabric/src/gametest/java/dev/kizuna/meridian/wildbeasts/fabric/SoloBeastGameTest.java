package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.human.server.HumanBirth;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesBirths;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicReference;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.Vec3;

/** 从数据登记的独行兽，每种都过一遍：有身体、分档、部位箱打哪伤哪、只会自己的招、招真的能打着。 */
public final class SoloBeastGameTest {
    private static final BlockPos SPOT = new BlockPos(3, 2, 3);
    private static final int SETTLE = 10;
    private static final float LIGHT = 0.5F;
    private static final double REACH = 2;
    private static final double RUN = 1.6;

    private static List<BeastSpecies> solos() {
        return BeastSpecies.values().stream().filter(species -> species != BeastSpecies.MOUNTAIN_WOLF).toList();
    }

    @GameTest
    public void everySpeciesHasABodyAnAgeAndASizePerTier(GameTestHelper test) {
        for (var species : solos()) {
            for (var tier : HumanoidTier.values()) {
                var beast = born(test, species, tier);
                var body = VanillaDamageFabric.inspectBody(beast).orElseThrow();
                test.assertTrue(body.getTemplate().getId().equals(species.qualifiedId()), species.id() + " 模板不对");
                test.assertTrue(HumanoidTier.of(body) == tier, species.id() + " 档不对：" + HumanoidTier.of(body));
                var years = species.years(WildBeastsFabric.rank(tier));
                double age = body.getVitality().getAgeSeconds() / HumanBirth.SECONDS_PER_YEAR;
                test.assertTrue(age >= years.low() && age <= years.high(), species.id() + " 年岁不对：" + age);
                beast.discard();
            }
            var item = WildBeastEntities.egg(species);
            test.assertTrue(species.egg() == (item != null), species.id() + " 有没有刷怪蛋和数据写的不一样");
            test.assertTrue(item == null || SpawnEggItem.getType(new ItemStack(item)) == WildBeastEntities.type(species),
                    species.id() + " 刷怪蛋不对");
        }
        test.assertTrue(!solos().isEmpty(), "一种独行兽都没登记");
        test.succeed();
    }

    @GameTest
    public void tiersSyncTheirModelAndSize(GameTestHelper test) {
        var species = solos().getFirst();
        var beast = born(test, species, HumanoidTier.TRUE_QI);
        test.runAfterDelay(SETTLE, () -> {
            var rank = WildBeastsFabric.rank(HumanoidTier.TRUE_QI);
            test.assertTrue(beast.rank() == rank, "档没同步：" + beast.rank());
            test.assertTrue(Math.abs(beast.getAttributeValue(Attributes.SCALE) - species.shape().size(rank)) < 1e-6,
                    "个头没跟着档走：" + beast.getAttributeValue(Attributes.SCALE));
            beast.discard();
            test.succeed();
        });
    }

    /** 离瞄着的那一点不到半个身宽就算到了，偏哪边都一样；差几分不算到的话，跑快了会绕着它打圈。 */
    @GameTest
    public void everyRunnerReachesAWaypointFromAnySide(GameTestHelper test) {
        Ground.lay(test);
        for (var species : solos()) {
            if (!(species.build() instanceof QuadrupedBuild)) {
                continue;
            }
            for (var tier : HumanoidTier.values()) {
                var beast = born(test, species, tier);
                beast.setNoAi(true);
                // 个头平常要等身体绑上才跟着档走，这里一刻都不等，自己先摆好。
                beast.getAttribute(Attributes.SCALE).setBaseValue(species.shape().size(WildBeastsFabric.rank(tier)));
                beast.refreshDimensions();
                beast.snapTo(test.absoluteVec(new Vec3(1.5, 2, 3.5)), 0, 0);
                beast.setOnGround(true);
                var goal = test.absoluteVec(new Vec3(6.5, 2, 3.5));
                var navigation = beast.getNavigation();
                test.assertTrue(navigation.moveTo(goal.x, goal.y, goal.z, RUN), species.id() + " 找不到路");
                var path = navigation.getPath();
                test.assertTrue(path.getNodeCount() > 3, species.id() + " 路太短：" + path.getNodeCount());
                Vec3 aim = path.getEntityPosAtNode(beast, 2);
                double off = beast.getBbWidth() * 0.4;
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) {
                        path.setNextNodeIndex(2);
                        beast.setPos(aim.add(x * off, 0, z * off));
                        beast.setOnGround(true);
                        navigation.tick();
                        test.assertTrue(path.getNextNodeIndex() > 2, species.id() + " " + tier + " 身宽 "
                                + beast.getBbWidth() + "，偏 " + x + "," + z + " 时到了路点却不算到");
                    }
                }
                beast.discard();
            }
        }
        test.succeed();
    }

    /** 直着跑一趟：路上身子一直朝着去处，不打圈。 */
    @GameTest(maxTicks = 100)
    public void aRunningHorseKeepsFacingWhereItGoes(GameTestHelper test) {
        runsStraight(test, "horse", HumanoidTier.MORTAL);
    }

    @GameTest(maxTicks = 100)
    public void aRunningBearKeepsFacingWhereItGoes(GameTestHelper test) {
        runsStraight(test, "bear", HumanoidTier.MORTAL);
    }

    @GameTest(maxTicks = 100)
    public void aRunningTrueQiLeopardKeepsFacingWhereItGoes(GameTestHelper test) {
        runsStraight(test, "leopard", HumanoidTier.TRUE_QI);
    }

    private static void runsStraight(GameTestHelper test, String id, HumanoidTier tier) {
        Ground.lay(test);
        var beast = born(test, solos().stream().filter(species -> species.id().equals(id)).findFirst().orElseThrow(), tier);
        beast.removeAllGoals(own -> true);
        // 横里偏开一点起跑，逼它自己找回路线。
        beast.snapTo(test.absoluteVec(new Vec3(1.2, 2, 3.2)), 0, 0);
        var goal = test.absoluteVec(new Vec3(6.5, 2, 3.5));
        // 定时回调里不能再挂定时回调：原版正遍历着那张表，一扩容整个测试服就崩。逐刻的检查先挂好，起跑后才有路可查。
        var heading = new AtomicReference<Vec3>();
        test.onEachTick(() -> {
            if (heading.get() != null && !beast.getNavigation().isDone()) {
                test.assertTrue(Vec3.directionFromRotation(0, beast.getYRot()).dot(heading.get()) > 0,
                        id + " 跑到 " + test.relativeVec(beast.position()) + " 掉了头，朝向 " + beast.getYRot());
            }
        });
        test.runAfterDelay(SETTLE, () -> {
            Vec3 toward = goal.subtract(beast.position()).horizontal().normalize();
            heading.set(toward);
            beast.setYRot((float) Math.toDegrees(Math.atan2(-toward.x, toward.z)));
            beast.setYBodyRot(beast.getYRot());
            test.assertTrue(beast.getNavigation().moveTo(goal.x, goal.y, goal.z, RUN), id + " 找不到路");
            test.succeedWhen(() -> {
                test.assertTrue(beast.getNavigation().isDone(), id + " 还没跑到：" + test.relativeVec(beast.position()));
                test.assertTrue(beast.position().distanceTo(goal) < 2, id + " 停在半路：" + test.relativeVec(beast.position()));
                beast.discard();
            });
        });
    }

    @GameTest
    public void meleeHurtsExactlyThePartUnderTheCrosshair(GameTestHelper test) {
        for (var species : solos()) {
            if (!(species.build() instanceof QuadrupedBuild) || !sampled(species)) {
                continue; // 鸟站着收翅，蛇歇着打弯，箱子和量的时候不一样，另在 BirdGameTest、SnakeGameTest 里对
            }
            for (var box : species.build().hitboxes().boxes()) {
                var beast = born(test, species, HumanoidTier.MORTAL);
                beast.setNoAi(true);
                beast.snapTo(beast.position(), 0, 0);
                beast.setYBodyRot(0);
                beast.setYHeadRot(0);
                var player = test.makeMockServerPlayerInLevel();
                Vec3 target = beast.position().add(box.center().x(), box.center().y(), box.center().z());
                Vec3 eye = target.add(outward(box).scale(REACH));
                player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target);
                // 走准星选中的那条路记下落点，再问伤害该落在哪。
                ProjectileUtil.getHitResultOnViewVector(player, entity -> entity == beast, REACH + 1);
                var source = test.getLevel().damageSources().playerAttack(player);
                var first = VanillaDamageFabric.aimedPart(beast, source);
                for (int i = 0; i < 5; i++) {
                    test.assertTrue(VanillaDamageFabric.aimedPart(beast, source).equals(first), "同一下打出了不同部位");
                }
                test.assertTrue(first.isPresent(), species.id() + " 的 " + box.id() + " 打空了");
                test.assertTrue(first.equals(Optional.of(box.part())) || covered(species, box, first.get()),
                        species.id() + " 对着 " + box.id() + " 打到了 " + first);
                beast.hurtServer(test.getLevel(), source, LIGHT);
                player.discard();
                beast.discard();
            }
        }
        test.succeed();
    }

    /** 二十几匹马的箱子是同一套，只量最高、最矮的两匹和枣红。 */
    private static boolean sampled(BeastSpecies species) {
        return species.kin().equals(species.id()) || List.of("zhuahuang", "foal").contains(species.id());
    }

    /** 相邻的箱在外侧叠着时，先碰到的那个算数。 */
    private static boolean covered(BeastSpecies species, PartBox aimed, String struck) {
        return species.build().hitboxes().boxes().stream().filter(box -> box.part().equals(struck))
                .anyMatch(box -> Math.abs(box.center().y() - aimed.center().y()) < box.half().y() + 1e-3
                        && Math.abs(box.center().z() - aimed.center().z()) < box.half().z() + 1e-3);
    }

    private static Vec3 outward(PartBox box) {
        return new Vec3(box.center().x() < -1e-3 ? -1 : 1, 0, 0);
    }

    @GameTest
    public void aSpeciesKnowsOnlyItsOwnMoves(GameTestHelper test) {
        for (var species : solos()) {
            var beast = born(test, species, HumanoidTier.MORTAL);
            var wanted = species.moves().stream().map(move -> species.technique(move.act()))
                    .collect(Collectors.toSet());
            test.assertTrue(BeastCasts.known(beast).equals(wanted),
                    species.id() + " 会的招不对：" + BeastCasts.known(beast) + "，该是 " + wanted);
            for (var technique : wanted) {
                test.assertTrue(BeastAct.of(species, technique).knownTo(species), technique + " 没有对应的动作");
            }
            beast.discard();
        }
        var wolf = born(test, BeastSpecies.MOUNTAIN_WOLF, HumanoidTier.MORTAL);
        test.assertTrue(BeastCasts.known(wolf).stream().noneMatch(id -> id.contains("tiger")), "狼会了虎的招");
        wolf.act(BeastAct.SWIPE);
        test.assertTrue(wolf.act() == BeastAct.NONE, "狼没有掌击，却在做 " + wolf.act());
        wolf.discard();
        test.succeed();
    }

    @GameTest(maxTicks = 400)
    public void tigerPounceLands(GameTestHelper test) {
        strike(test, "pounce", new Vec3(0, 0, 4));
    }

    @GameTest(maxTicks = 100)
    public void tigerSwipeLands(GameTestHelper test) {
        strike(test, "swipe", new Vec3(0, 0, 1.8));
    }

    @GameTest(maxTicks = 100)
    public void tigerHeaveLands(GameTestHelper test) {
        strike(test, "heave", new Vec3(0, 0, 1.6));
    }

    @GameTest(maxTicks = 100)
    public void tigerTailSweepsWhatStandsBehind(GameTestHelper test) {
        strike(test, "tail", new Vec3(0, 0, -2));
    }

    @GameTest(maxTicks = 100)
    public void tigerTurnsItsBackToSweep(GameTestHelper test) {
        strike(test, "tail", new Vec3(0, 0, 2), tiger(), true);
    }

    @GameTest(maxTicks = 100)
    public void horseTurnsItsRumpToKick(GameTestHelper test) {
        strike(test, "kick", new Vec3(0, 0, 2), species("horse"), true);
    }

    @GameTest(maxTicks = 100)
    public void donkeyRearsAtWhatStandsInFront(GameTestHelper test) {
        strike(test, "rear", new Vec3(0, 0, 1.6), species("donkey"), true);
    }

    @GameTest(maxTicks = 100)
    public void bearSlamLands(GameTestHelper test) {
        strike(test, "slam", new Vec3(0, 0, 2.2), species("bear"), true);
    }

    @GameTest(maxTicks = 100)
    public void bearRendLands(GameTestHelper test) {
        strike(test, "rend", new Vec3(0, 0, 1.4), species("bear"), true);
    }

    private static BeastSpecies species(String id) {
        return BeastSpecies.values().stream().filter(species -> species.id().equals(id)).findFirst().orElseThrow();
    }

    private static void strike(GameTestHelper test, String move, Vec3 offset) {
        strike(test, move, offset, tiger(), false);
    }

    /** 摆好位置只放这一招：动作要对，猎物要掉血。{@code turn} 为真时照追猎那样先转身再出招。 */
    private static void strike(GameTestHelper test, String move, Vec3 offset, BeastSpecies species, boolean turn) {
        var beast = born(test, species, HumanoidTier.MORTAL);
        beast.snapTo(Vec3.atBottomCenterOf(test.absolutePos(offset.z < 0 ? new BlockPos(3, 2, 5) : new BlockPos(3, 2, 1))),
                0, 0);
        beast.setYBodyRot(0);
        beast.setYHeadRot(0);
        beast.removeFreeWill();
        Villager prey = EntityTypes.VILLAGER.create(test.getLevel(), EntitySpawnReason.COMMAND);
        prey.setNoAi(true);
        prey.snapTo(beast.position().add(offset), 180, 0);
        test.getLevel().addFreshEntity(prey);
        float whole = prey.getHealth();
        String technique = species.technique(move);
        test.runAfterDelay(SETTLE, () -> {
            if (turn) {
                BeastHuntGoal.face(beast, prey, technique);
            }
            Ground.cast(test, beast, prey, technique);
            test.succeedWhen(() -> test.assertTrue(prey.getHealth() < whole, move + " 没打着"));
        });
        test.runAfterDelay(SETTLE + 3, () -> test.assertTrue(beast.act() == BeastAct.of(species, technique),
                move + " 时在做 " + beast.act()));
    }

    @GameTest(maxTicks = 400)
    public void aHuntingTigerReallyStrikes(GameTestHelper test) {
        var beast = born(test, tiger(), HumanoidTier.MORTAL);
        Villager prey = test.spawn(EntityTypes.VILLAGER, new BlockPos(6, 2, 6));
        prey.setNoAi(true);
        float whole = prey.getHealth();
        test.runAfterDelay(SETTLE, () -> beast.setTarget(prey));
        test.succeedWhen(() -> test.assertTrue(prey.getHealth() < whole, "一下也没打着"));
    }

    @GameTest
    public void biomesDecideWhichSpeciesAppear(GameTestHelper test) {
        var biomes = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var random = new SplittableRandom(5);
        test.assertTrue(BeastSpawner.pick(biomes.getOrThrow(Biomes.DESERT), random).isEmpty(), "沙漠里也出兽");
        var jungle = drawn(biomes.getOrThrow(Biomes.JUNGLE), random);
        test.assertTrue(jungle.contains(tiger()) && !jungle.contains(BeastSpecies.MOUNTAIN_WOLF),
                "丛林该有虎、没有山狼：" + ids(jungle));
        var taiga = drawn(biomes.getOrThrow(Biomes.TAIGA), random);
        test.assertTrue(taiga.contains(tiger()) && taiga.contains(BeastSpecies.MOUNTAIN_WOLF), "针叶林该有虎和山狼：" + ids(taiga));
        test.succeed();
    }

    private static Set<BeastSpecies> drawn(Holder<Biome> biome, RandomGenerator random) {
        return IntStream.range(0, 200).mapToObj(i -> BeastSpawner.pick(biome, random).orElseThrow())
                .collect(Collectors.toSet());
    }

    private static List<String> ids(Set<BeastSpecies> species) {
        return species.stream().map(BeastSpecies::id).sorted().toList();
    }

    private static BeastSpecies tiger() {
        return BeastSpecies.of("meridian_wild_beasts:tiger").orElseThrow();
    }

    private static WildBeast born(GameTestHelper test, BeastSpecies species, HumanoidTier tier) {
        Ground.lay(test);
        var beast = WildBeastEntities.type(species).create(test.getLevel(), EntitySpawnReason.COMMAND);
        beast.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SPOT)), 0, 0);
        HumanoidSpeciesBirths.birth(beast, tier);
        test.getLevel().addFreshEntity(beast);
        return beast;
    }
}
