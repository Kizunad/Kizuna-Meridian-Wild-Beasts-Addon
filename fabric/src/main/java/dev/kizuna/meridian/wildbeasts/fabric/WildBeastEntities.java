package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.AvianBuild;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.SerpentBuild;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

/** 实体类型、刷怪蛋和创造栏，模组初始化时登记一次。 */
public final class WildBeastEntities {
    private static final int TRACKING_RANGE_CHUNKS = 10;
    private static final Map<EntityType<?>, BeastSpecies> SPECIES = new HashMap<>();
    private static final Map<BeastSpecies, EntityType<WildBeast>> TYPES = new LinkedHashMap<>();
    private static final Map<BeastSpecies, Item> EGGS = new LinkedHashMap<>();

    private WildBeastEntities() { }

    static void register() {
        for (var species : BeastSpecies.values()) {
            var id = id(species.id());
            var shape = species.shape();
            EntityType.EntityFactory<WildBeast> factory = species == BeastSpecies.MOUNTAIN_WOLF
                    ? (type, level) -> new MountainWolf(cast(type), level)
                    : species.build() instanceof AvianBuild ? (type, level) -> new Bird(cast(type), level)
                    : species.build() instanceof SerpentBuild ? (type, level) -> new Snake(cast(type), level)
                    : species.mount().isPresent() ? (type, level) -> new Steed(cast(type), level)
                    : (type, level) -> new SoloBeast(cast(type), level);
            // 杂项类别不占原版被动动物的名额；数量由本仓自己的调度管。
            var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, id,
                    EntityType.Builder.of(factory, MobCategory.MISC)
                            .sized((float) shape.width(), (float) shape.height()).eyeHeight((float) shape.eyeHeight())
                            .clientTrackingRange(TRACKING_RANGE_CHUNKS)
                            .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));
            SPECIES.put(type, species);
            TYPES.put(species, type);
            FabricDefaultAttributeRegistry.register(type, species.mount().isPresent()
                    ? Steed.attributes(species) : WildBeast.attributes(species));
            if (species.egg()) {
                EGGS.put(species, egg(id, type));
            }
        }
        WildBeastItems.register();
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("wild_beasts"), FabricCreativeModeTab.builder()
                .title(Component.translatable("itemGroup." + WildBeastContent.NAMESPACE))
                .icon(() -> new ItemStack(mountainWolfEgg()))
                .displayItems((context, entries) -> {
                    EGGS.values().forEach(entries::accept);
                    WildBeastItems.all().forEach(entries::accept);
                    WildBeastItems.tack().forEach(entries::accept);
                }).build());
    }

    private static Item egg(Identifier entity, EntityType<?> type) {
        var id = entity.withSuffix("_spawn_egg");
        return Registry.register(BuiltInRegistries.ITEM, id, new SpawnEggItem(new Item.Properties().spawnEgg(type)
                .setId(ResourceKey.create(Registries.ITEM, id))));
    }

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(WildBeastContent.NAMESPACE, path);
    }

    public static BeastSpecies species(EntityType<?> type) {
        var species = SPECIES.get(type);
        if (species == null) {
            throw new IllegalArgumentException("不是本仓的野兽：" + type);
        }
        return species;
    }

    public static EntityType<WildBeast> type(BeastSpecies species) {
        return TYPES.get(species);
    }

    public static Map<BeastSpecies, EntityType<WildBeast>> types() {
        return Collections.unmodifiableMap(TYPES);
    }

    /** 图标还没画的种没有刷怪蛋，返回 null。 */
    public static Item egg(BeastSpecies species) {
        return EGGS.get(species);
    }

    public static EntityType<MountainWolf> mountainWolf() {
        return cast(type(BeastSpecies.MOUNTAIN_WOLF));
    }

    public static Item mountainWolfEgg() {
        return egg(BeastSpecies.MOUNTAIN_WOLF);
    }

    /** 登记时哪种兽配哪个类是写死的，这里只把类型参数找回来。 */
    @SuppressWarnings("unchecked")
    private static <T extends WildBeast> EntityType<T> cast(EntityType<?> type) {
        return (EntityType<T>) type;
    }
}
