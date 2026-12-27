package dev.kizuna.meridian.wildbeasts.fabric;

import static dev.kizuna.meridian.wildbeasts.fabric.MountainWolfBodyGameTest.commanded;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.timeline.fabric.Timeline;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** 野兽身上的东西都有用处：配方读得进来，每样至少一张认得它；头狼长牙只在头狼嘴里；猎到少见的记一笔。 */
public final class BeastMaterialsGameTest {
    private static final int RECIPES = 24;
    /** 要先做新东西才有用处的。 */
    private static final Set<String> WAITING =
            Set.of("white_brow_pelt", "white_brow_skull", "dark_serpent_scale", "dark_serpent_spine");
    private static final int CREDIT_TICKS = 100;

    @GameTest
    public void everyMaterialHasAUse(GameTestHelper test) {
        var recipes = test.getLevel().getServer().getRecipeManager().getRecipes();
        var own = recipes.stream()
                .filter(recipe -> recipe.id().identifier().getNamespace().equals(WildBeastEntities.id("x").getNamespace()))
                .toList();
        test.assertTrue(own.size() == RECIPES, "野兽仓的配方读进来 " + own.size() + " 张，该有 " + RECIPES + " 张");
        var idle = new ArrayList<String>();
        for (var item : WildBeastItems.all()) {
            var stack = new ItemStack(item);
            String name = BuiltInRegistries.ITEM.getKey(item).getPath();
            boolean used = recipes.stream().flatMap(recipe -> recipe.value().placementInfo().ingredients().stream())
                    .anyMatch(ingredient -> ingredient.test(stack));
            if (used == WAITING.contains(name)) {
                idle.add(name);
            }
        }
        test.assertTrue(idle.isEmpty(), "用处和登记的对不上：" + idle);
        test.succeed();
    }

    @GameTest
    public void plainHidesCountAsLeatherButFinePeltsDoNot(GameTestHelper test) {
        var leathers = TagKey.create(Registries.ITEM, Identifier.parse("c:leathers"));
        for (var item : WildBeastItems.all()) {
            String name = BuiltInRegistries.ITEM.getKey(item).getPath();
            boolean plain = Set.of("torn_wolf_pelt", "horse_hide", "donkey_hide").contains(name);
            test.assertTrue(new ItemStack(item).is(leathers) == plain, name + " 算不算皮革不对");
        }
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void onlyTheAgedLeaderDropsTheLongFang(GameTestHelper test) {
        test.assertTrue(!dropsLongFang(test, HumanoidTier.TRUE_QI, null), "没有群的狼掉了头狼长牙");
        test.assertTrue(!dropsLongFang(test, HumanoidTier.TRUE_QI, false), "跟着走的狼掉了头狼长牙");
        test.assertTrue(!dropsLongFang(test, HumanoidTier.WANDERING_QI, true), "没通真炁的头狼掉了长牙");
        test.assertTrue(dropsLongFang(test, HumanoidTier.TRUE_QI, true), "头狼没掉长牙");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void rareHuntsGoOnTheRecordAndCommonOnesDoNot(GameTestHelper test) {
        var hunter = test.makeMockServerPlayerInLevel();
        for (var tier : List.of(HumanoidTier.MORTAL, HumanoidTier.TRUE_QI)) {
            var wolf = commanded(test, tier);
            wolf.setLastHurtByPlayer(hunter, CREDIT_TICKS);
            wolf.kill(test.getLevel());
        }
        test.assertTrue(deeds(test, hunter.getUUID()).isEmpty(), "寻常的狼也记了：" + deeds(test, hunter.getUUID()));
        var unseen = leader(test, HumanoidTier.TRUE_QI);
        unseen.kill(test.getLevel());
        test.assertTrue(deeds(test, hunter.getUUID()).isEmpty(), "不是他打死的也记在他头上");
        var leader = leader(test, HumanoidTier.TRUE_QI);
        leader.setLastHurtByPlayer(hunter, CREDIT_TICKS);
        leader.kill(test.getLevel());
        var recorded = deeds(test, hunter.getUUID());
        test.assertTrue(recorded.equals(List.of(WildBeastEntities.id(BeastDeeds.PACK_LEADER).toString())),
                "头狼没记对：" + recorded);
        test.getEntities(EntityTypes.ITEM).forEach(item -> item.discard());
        hunter.discard();
        test.succeed();
    }

    @GameTest
    public void onlyTheTigerKingAndTheDarkSerpentCountBySpecies(GameTestHelper test) {
        for (var species : BeastSpecies.values()) {
            var beast = (WildBeast) WildBeastEntities.type(species).create(test.getLevel(), EntitySpawnReason.COMMAND);
            String expected = switch (species.id()) {
                case "white_brow_tiger" -> BeastDeeds.TIGER_KING;
                case "dark_serpent" -> BeastDeeds.DARK_SERPENT;
                default -> "";
            };
            test.assertTrue(BeastDeeds.of(beast).equals(expected), species.id() + " 记成了 " + BeastDeeds.of(beast));
            test.assertTrue(expected.isEmpty() || Timeline.knows(test.getLevel().getServer(),
                    WildBeastEntities.id(expected).toString()), expected + " 没登记");
            beast.discard();
        }
        test.succeed();
    }

    private static List<String> deeds(GameTestHelper test, UUID hunter) {
        return Timeline.deedsOf(test.getLevel().getServer(), hunter).stream().map(deed -> deed.getType()).toList();
    }

    private static MountainWolf leader(GameTestHelper test, HumanoidTier tier) {
        var wolf = commanded(test, tier);
        wolf.join(new BeastPack(UUID.randomUUID(), wolf.getUUID(), 3));
        return wolf;
    }

    private static boolean dropsLongFang(GameTestHelper test, HumanoidTier tier, Boolean leads) {
        var wolf = commanded(test, tier);
        if (leads != null) {
            wolf.join(new BeastPack(UUID.randomUUID(), leads ? wolf.getUUID() : UUID.randomUUID(), 3));
        }
        wolf.kill(test.getLevel());
        boolean found = false;
        for (var item : test.getEntities(EntityTypes.ITEM)) {
            found |= BuiltInRegistries.ITEM.getKey(((ItemEntity) item).getItem().getItem()).getPath()
                    .equals("leader_wolf_fang");
            item.discard();
        }
        return found;
    }
}
