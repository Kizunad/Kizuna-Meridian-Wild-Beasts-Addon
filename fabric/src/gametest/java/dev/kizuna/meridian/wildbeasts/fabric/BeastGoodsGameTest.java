package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.backpack3d.api.NpcEquipment;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/** 野兽材料做的行头：六件一起穿得上，还留着腰带、帽子、衣裳的位子；玄鳞甲的防护在札甲和山文甲之间。 */
public final class BeastGoodsGameTest {
    private static final List<String> OWN = List.of("dark_scale_cuirass", "leader_fang_pendant", "golden_claw_pendant",
            "eagle_talon_pendant", "golden_plume_fan", "egret_hat_plume");
    private static final List<String> EVERYDAY = List.of("bs3d_gear:chang_shan", "bs3d_gear:yao_dai", "bs3d_gear:fang_jin");

    @GameTest
    public void allSixGoOnTogetherWithEverydayClothes(GameTestHelper test) {
        var wearer = test.spawn(EntityTypes.VILLAGER, 2, 2, 2);
        var ids = new ArrayList<>(EVERYDAY);
        OWN.forEach(name -> ids.add(WildBeastEntities.id(name).toString()));
        ids.forEach(id -> NpcEquipment.wear(wearer, stack(id)));
        var worn = NpcEquipment.worn(wearer).stream()
                .map(piece -> BuiltInRegistries.ITEM.getKey(piece.stack().getItem()).toString()).toList();
        test.assertTrue(worn.size() == ids.size() && worn.containsAll(ids), "穿上的是 " + worn);
        test.succeed();
    }

    @GameTest
    public void theCuirassSitsBetweenLamellarAndMountainPattern(GameTestHelper test) {
        double own = armor(WildBeastEntities.id("dark_scale_cuirass").toString());
        test.assertTrue(armor("bs3d_gear:zha_jia_shen") < own && own < armor("bs3d_gear:shan_wen_shen"), "玄鳞甲防护 " + own);
        var cuirass = stack(WildBeastEntities.id("dark_scale_cuirass").toString());
        test.assertTrue(cuirass.isValidRepairItem(new ItemStack(BuiltInRegistries.ITEM.getValue(
                WildBeastEntities.id("dark_serpent_scale")))), "玄蛇鳞修不了玄鳞甲");
        test.succeed();
    }

    private static double armor(String id) {
        return stack(id).get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().stream()
                .filter(entry -> entry.attribute().equals(Attributes.ARMOR))
                .mapToDouble(entry -> entry.modifier().amount()).sum();
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow());
    }
}
