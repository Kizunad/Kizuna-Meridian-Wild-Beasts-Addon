package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.storage.loot.LootTable;

/** 野兽身上取下来的东西，和各档掉什么。 */
public final class WildBeastItems {
    static final List<String> NAMES = List.of("wolf_pelt", "torn_wolf_pelt", "wolf_fang", "leader_wolf_fang",
            "tiger_pelt", "tiger_bone", "leopard_pelt", "leopard_fang",
            "dhole_pelt", "dhole_tail", "bear_pelt", "bear_gall",
            "bear_paw", "horse_hide", "horse_mane", "donkey_hide",
            "donkey_hoof", "white_brow_pelt", "white_brow_skull", "eagle_feather",
            "eagle_talon", "golden_eagle_plume", "golden_eagle_claw", "crane_feather",
            "egret_plume", "cormorant_feather", "pheasant_tail", "viper_skin",
            "viper_gall", "dark_serpent_scale", "dark_serpent_spine");
    /** 头狼另加的一张，在它那一档以外再掉。 */
    static final ResourceKey<LootTable> LEADER_LOOT = ResourceKey.create(Registries.LOOT_TABLE,
            WildBeastEntities.id("entities/mountain_wolf/leader"));
    private static final List<Item> ITEMS = new ArrayList<>();

    private WildBeastItems() { }

    static void register() {
        for (String name : NAMES) {
            var id = WildBeastEntities.id(name);
            var lore = Component.translatable(id.toLanguageKey("item", "description"))
                    .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false));
            ITEMS.add(Registry.register(BuiltInRegistries.ITEM, id, new Item(new Item.Properties()
                    .component(DataComponents.LORE, new ItemLore(List.of(lore)))
                    .setId(ResourceKey.create(Registries.ITEM, id)))));
        }
    }

    public static List<Item> all() {
        return List.copyOf(ITEMS);
    }

    /** 每档一张掉落表，数据包可以改：{@code entities/<兽>/<档>}。 */
    static ResourceKey<LootTable> loot(BeastSpecies species, HumanoidTier tier) {
        return ResourceKey.create(Registries.LOOT_TABLE,
                WildBeastEntities.id("entities/" + species.id() + "/" + tier.id()));
    }
}
