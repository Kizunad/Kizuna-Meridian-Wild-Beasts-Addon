package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.human.server.HumanContent;
import dev.kizuna.meridian.human.server.HumanDamage;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesHooks;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.humanoid.server.SpeciesBodyRules;
import dev.kizuna.meridian.vanilla.fabric.DamageEquipmentOverrides;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.AvianBuild;
import dev.kizuna.meridian.wildbeasts.server.BeastBody;
import dev.kizuna.meridian.wildbeasts.server.BeastRank;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedAnatomy;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild;
import dev.kizuna.meridian.wildbeasts.server.SerpentBuild;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import java.nio.file.Path;
import java.util.List;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 江湖野兽入口。每种兽登记成类人宿主下的一个物种：身体、存档、欠区域的账、释放都由宿主照管，
 * 本仓给模板、按年数出生和致死规则。不换脑（brain = false），也不算生人（living = false）。
 */
public final class WildBeastsFabric implements ModInitializer {
    private static final String ENTRY = """
            [species."%1$s"]
            template = "%1$s"
            default_tier = "mortal"
            brain = false
            living = false
            [species."%1$s".profile]
            true_qi_base_probability = 0.0
            opening_count_multiplier = 1.0
            fill_multiplier = 1.0
            wall_fill_multiplier = 1.0
            arm_opening_weight = 1.0
            foot_opening_weight = 1.0
            """;
    /** 挨打的分组和出手的肌肉。打在身上的都按部位箱落（box_*）；其余几组只给不冲着某处来的伤用。 */
    private static final String QUADRUPED_DAMAGE_TABLES = """
            [anatomies]
            head = ["head"]
            torso = ["neck", "chest", "rump"]
            legs = ["front_left_leg", "front_right_leg", "hind_left_leg", "hind_right_leg"]
            tail = ["tail"]
            [aims]
            head_neck = ["head", "neck"]
            arms = ["front_left_leg", "front_right_leg"]
            trunk = ["chest", "rump"]
            unattributed = ["chest", "rump", "front_left_leg", "front_right_leg", "hind_left_leg", "hind_right_leg"]
            %s
            [muscle]
            tissue_tag = "meridian_wild_beasts:neck_muscle"
            left_parts = ["neck"]
            right_parts = ["neck"]
            leg_tissue_tag = "meridian_wild_beasts:leg_muscle"
            left_leg = ["front_left_leg_muscle", "hind_left_leg_muscle"]
            right_leg = ["front_right_leg_muscle", "hind_right_leg_muscle"]
            """;
    private static final String AVIAN_DAMAGE_TABLES = """
            [anatomies]
            head = ["head"]
            torso = ["body", "left_wing", "right_wing"]
            legs = ["talons"]
            [aims]
            head_neck = ["head"]
            arms = ["left_wing", "right_wing"]
            trunk = ["body"]
            unattributed = ["body", "left_wing", "right_wing"]
            %s
            [muscle]
            tissue_tag = "meridian_wild_beasts:neck_muscle"
            left_parts = ["head"]
            right_parts = ["head"]
            leg_tissue_tag = "meridian_wild_beasts:leg_muscle"
            left_leg = ["left_talon_muscle"]
            right_leg = ["right_talon_muscle"]
            """;
    /** 蛇没有腿：腿法那几栏填中段和尾段，绊、扫落在尾段上。 */
    private static final String SERPENT_DAMAGE_TABLES = """
            [anatomies]
            head = ["head"]
            torso = ["front", "middle"]
            legs = ["rear"]
            [aims]
            head_neck = ["head", "front"]
            arms = ["middle"]
            trunk = ["front", "middle"]
            unattributed = ["front", "middle", "rear"]
            %s
            [muscle]
            tissue_tag = "meridian_wild_beasts:neck_muscle"
            left_parts = ["head"]
            right_parts = ["head"]
            leg_tissue_tag = "meridian_wild_beasts:coil_muscle"
            left_leg = ["middle_muscle"]
            right_leg = ["rear_muscle"]
            """;
    private static WildBeastConfig config;
    private static BeastSpawner spawner;

    @Override
    public void onInitialize() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(WildBeastConfig.FILE);
        config = WildBeastConfig.load(path);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            if (success) {
                config = WildBeastConfig.load(path);
            }
        });
        WildBeastEntities.register();
        TackCommand.register();
        DamageEquipmentOverrides.register(new BardingArmor());
        ServerLifecycleEvents.SERVER_STARTED.register(server -> spawner = new BeastSpawner());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (spawner != null) {
                spawner.tick(server, config);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> spawner = null);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
            if (source.getDirectEntity() instanceof WildBeast beast) {
                beast.bit(target, taken);
            }
        });
        // 内容包只有一份，跟着第一种一起交。
        var bundles = List.of(WildBeastContent.bundle());
        for (var species : BeastSpecies.values()) {
            HumanoidSpeciesHooks.registerAll(ENTRY.formatted(species.qualifiedId()), rules(species), entity -> true,
                    bundles);
            bundles = List.of();
            HumanDamage.registerTemplateDefaults(species.qualifiedId(), HumanContent.TEMPLATE_ID);
            VanillaDamageFabric.registerTemplateDefaultTables(species.qualifiedId(), damageTables(species));
        }
    }

    /** 每个部位箱各成一个瞄准组，组里只有它自己。 */
    private static String damageTables(BeastSpecies species) {
        String tables = switch (species.build()) {
            case QuadrupedBuild quadruped -> QUADRUPED_DAMAGE_TABLES;
            case AvianBuild bird -> AVIAN_DAMAGE_TABLES;
            case SerpentBuild snake -> SERPENT_DAMAGE_TABLES;
        };
        return tables.formatted(species.build().hitboxes().boxes().stream()
                .map(PartBox::part).distinct()
                .map(part -> "%s = [\"%s\"]".formatted(QuadrupedAnatomy.hitGroup(part), part))
                .collect(Collectors.joining("\n")));
    }

    private static SpeciesBodyRules rules(BeastSpecies species) {
        var template = WildBeastContent.template(species);
        return new SpeciesBodyRules(
                request -> BeastBody.born(template, species, request.bodyId(), request.now(), rank(request.tier()),
                        request.random()),
                (wounded, human) -> BeastBody.lethal(wounded),
                (spawn, random) -> naturalTier(config, random));
    }

    static HumanoidTier naturalTier(WildBeastConfig config, RandomGenerator random) {
        double roll = random.nextDouble();
        if (roll < config.trueQiChance()) {
            return HumanoidTier.TRUE_QI;
        }
        return roll < config.trueQiChance() + config.wanderingChance() ? HumanoidTier.WANDERING_QI
                : HumanoidTier.MORTAL;
    }

    static BeastRank rank(HumanoidTier tier) {
        return switch (tier) {
            case MORTAL -> BeastRank.UNOPENED;
            case WANDERING_QI -> BeastRank.WANDERING;
            case TRUE_QI -> BeastRank.TRUE;
        };
    }
}
