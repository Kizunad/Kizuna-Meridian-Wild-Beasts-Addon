package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** 鞍具物品：上鞍、换鞍、卸鞍、鞍包、死后掉落，各套的好处，和野外走失的鞍马。 */
public final class TackGameTest {
    private static final Input HARD = new Input(true, false, false, false, false, false, true);

    @GameTest
    public void aWildHorseMustBeOnALeadFirst(GameTestHelper test) {
        var steed = steed(test, "yema_mu");
        var player = player(test);
        use(player, steed, Tack.PLAIN);
        test.assertTrue(steed.tack().isEmpty() && holds(player, Tack.PLAIN) == 1, "没套住的野马让人上了鞍");
        steed.setLeashedTo(player, true);
        use(player, steed, Tack.PLAIN);
        test.assertTrue(steed.tack().equals(List.of("plain")), "套住了还上不了鞍");
        test.assertTrue(holds(player, Tack.PLAIN) == 0, "上了鞍，手里的没少");
        test.assertTrue(steed.requiresCustomPersistence() && steed.kept(), "上过鞍的马还会自己消失");
        player.discard();
        test.succeed();
    }

    @GameTest
    public void swappingAndTakingOffGivesTheTackBack(GameTestHelper test) {
        var steed = steed(test, "junma");
        var player = player(test);
        steed.dress(List.of("plain"));
        use(player, steed, Tack.BARDING);
        test.assertTrue(steed.tack().equals(List.of("barding")) && holds(player, Tack.PLAIN) == 1, "换鞍没把旧的还回来");
        player.getInventory().clearContent();
        player.setShiftKeyDown(true);
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(steed.tack().isEmpty() && holds(player, Tack.BARDING) == 1, "潜行空手没卸下来");
        test.assertTrue(!steed.shuns() && steed.kept(), "卸了鞍的熟马又怕起人来");
        player.setShiftKeyDown(false);
        player.getInventory().clearContent();
        use(player, steed, Tack.PLAIN);
        test.assertTrue(steed.tack().equals(List.of("plain")), "熟马不拴绳就上不了鞍");
        player.discard();
        test.succeed();
    }

    @GameTest
    public void tackThatDoesNotFitStaysInHand(GameTestHelper test) {
        var steed = steed(test, "nag");
        var player = player(test);
        steed.dress(List.of("plain"));
        use(player, steed, Tack.BARDING);
        test.assertTrue(steed.tack().equals(List.of("plain")) && holds(player, Tack.BARDING) == 1, "驽马穿上了战马甲");
        player.discard();
        test.succeed();
    }

    @GameTest
    public void theEscortSaddleCarriesTwoBags(GameTestHelper test) {
        var steed = steed(test, "mongol");
        var player = player(test);
        steed.dress(List.of("escort"));
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 3));
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.containerMenu instanceof ChestMenu menu && menu.getContainer() == steed.bags(), "鞍包没打开");
        player.closeContainer();
        steed.bags().setItem(17, new ItemStack(Items.BREAD, 3));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
        test.assertTrue(steed.tack().equals(List.of("escort")), "包里有东西还卸下来了");
        player.closeContainer();
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        steed.saveWithoutId(output);
        var loaded = steed(test, "mongol");
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(),
                output.buildResult()));
        test.assertTrue(loaded.bags().getItem(17).is(Items.BREAD) && loaded.bags().getItem(17).getCount() == 3
                && loaded.kept(), "鞍包没存下来");
        player.discard();
        test.succeed();
    }

    @GameTest
    public void aDeadHorseLeavesItsTackAndBags(GameTestHelper test) {
        var steed = steed(test, "mongol");
        steed.dress(List.of("escort"));
        steed.bags().setItem(0, new ItemStack(Items.PAPER, 2));
        steed.dropEquipment(test.getLevel());
        var fallen = test.getLevel().getEntitiesOfClass(ItemEntity.class, steed.getBoundingBox().inflate(2)).stream()
                .map(ItemEntity::getItem).toList();
        test.assertTrue(fallen.stream().filter(stack -> stack.is(WildBeastItems.tack(Tack.ESCORT))).count() == 1,
                "鞍没掉或掉多了：" + fallen);
        test.assertTrue(fallen.stream().anyMatch(stack -> stack.is(Items.PAPER) && stack.getCount() == 2), "包里的东西没掉");
        test.succeed();
    }

    @GameTest
    public void bardingGuardsTheTrunkButNotTheLegs(GameTestHelper test) {
        var armor = new BardingArmor();
        var steed = steed(test, "junma");
        test.assertTrue(armor.armor(steed, "chest", Optional.empty()).isEmpty(), "没穿甲也有护甲");
        steed.dress(List.of("barding"));
        for (String part : List.of("head", "neck", "chest", "rump")) {
            test.assertTrue(armor.armor(steed, part, Optional.empty()).orElseThrow().armor() == BardingArmor.ARMOR,
                    part + " 没护住");
        }
        test.assertTrue(armor.armor(steed, "front_left_leg", Optional.empty()).isEmpty(), "腿上不该有甲");
        test.succeed();
    }

    /** 两匹一样的军马各奔两秒：官马鞍的少费一成气力；战马甲的跑得慢一成。 */
    @GameTest(maxTicks = 100)
    public void officialSavesBreathAndBardingSlowsTheRun(GameTestHelper test) {
        var plain = steed(test, "junma");
        var official = steed(test, "junma");
        var barded = steed(test, "junma");
        plain.dress(List.of("plain"));
        official.dress(List.of("official"));
        barded.dress(List.of("barding"));
        var riders = List.of(plain, official, barded).stream().map(steed -> {
            var rider = test.makeMockServerPlayerInLevel();
            test.assertTrue(rider.startRiding(steed), "骑不上去");
            rider.setLastClientInput(HARD);
            return rider;
        }).toList();
        test.runAfterDelay(40, () -> {
            double ratio = spent(test, official) / spent(test, plain);
            test.assertTrue(Math.abs(ratio - 0.9) < 0.02, "官马鞍费的气力是寻常鞍的 " + ratio);
            double pace = barded.getRiddenSpeed(riders.get(2)) / plain.getRiddenSpeed(riders.get(0));
            test.assertTrue(Math.abs(pace - 0.9) < 0.01, "战马甲的奔速是寻常鞍的 " + pace);
            riders.forEach(ServerPlayer::discard);
            test.succeed();
        });
    }

    @GameTest
    public void straysCarryEveryKindOfTackUntouched(GameTestHelper test) {
        steed(test, "nag").discard();
        var config = WildBeastConfig.load(FabricLoader.getInstance().getConfigDir().resolve(WildBeastConfig.FILE));
        var random = new SplittableRandom(5);
        var seen = new HashSet<String>();
        for (int i = 0; i < 60; i++) {
            var stray = BeastSpawner.spawnStray(test.getLevel(), test.absolutePos(new BlockPos(3, 1, 3)), config, random)
                    .orElseThrow();
            test.assertTrue(!stray.kept() && !stray.requiresCustomPersistence() && !stray.shuns(), "走失的鞍马一出来就算有主");
            boolean escort = Tack.ESCORT.on(stray.tack());
            test.assertTrue(escort != stray.bags().isEmpty(), "鞍包里的东西不对：" + stray.tack());
            seen.addAll(stray.tack());
            stray.discard();
        }
        test.assertTrue(seen.size() == Tack.values().length, "只出过 " + seen);
        test.succeed();
    }

    @GameTest
    public void aPlainSaddleCanBeCrafted(GameTestHelper test) {
        var leather = new ItemStack(Items.LEATHER);
        var input = CraftingInput.of(3, 3, List.of(leather, leather, leather, leather, new ItemStack(Items.STRING),
                leather, ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT), ItemStack.EMPTY));
        var made = test.getLevel().getServer().getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, input, test.getLevel()).orElseThrow();
        test.assertTrue(made.id().equals(ResourceKey.create(Registries.RECIPE, WildBeastEntities.id("plain_saddle")))
                && made.value().assemble(input).is(WildBeastItems.tack(Tack.PLAIN)), "做出来的不是寻常鞍：" + made.id());
        test.succeed();
    }

    /** 物种数据里写的每一套都有对应的物品，每件物品也都有马配得上。 */
    @GameTest
    public void everyTackKindIsAnItem(GameTestHelper test) {
        var kinds = new HashSet<String>();
        BeastSpecies.values().forEach(species -> species.mount().ifPresent(mount -> kinds.addAll(mount.tack())));
        test.assertTrue(kinds.stream().allMatch(kind -> Tack.of(kind).isPresent())
                && kinds.size() == Tack.values().length, "鞍具和物品对不上：" + kinds);
        test.succeed();
    }

    private static double spent(GameTestHelper test, Steed steed) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
        steed.saveWithoutId(output);
        return output.buildResult().getDoubleOr("Spent", 0);
    }

    private static void use(ServerPlayer player, Steed steed, Tack tack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WildBeastItems.tack(tack)));
        steed.mobInteract(player, InteractionHand.MAIN_HAND);
    }

    private static int holds(ServerPlayer player, Tack tack) {
        return player.getInventory().countItem(WildBeastItems.tack(tack));
    }

    /** 测试玩家按创造算，用掉的东西不会少；这里要看少没少。 */
    private static ServerPlayer player(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        player.getAbilities().instabuild = false;
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 1, 5))));
        return player;
    }

    private static Steed steed(GameTestHelper test, String id) {
        for (int x = 1; x <= 6; x++) {
            for (int z = 1; z <= 6; z++) {
                test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        var species = BeastSpecies.of(WildBeastContent.NAMESPACE + ":" + id).orElseThrow();
        var steed = (Steed) WildBeastEntities.type(species).create(test.getLevel(), EntitySpawnReason.COMMAND);
        steed.snapTo(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 1, 3))), 0, 0);
        test.getLevel().addFreshEntity(steed);
        return steed;
    }
}
