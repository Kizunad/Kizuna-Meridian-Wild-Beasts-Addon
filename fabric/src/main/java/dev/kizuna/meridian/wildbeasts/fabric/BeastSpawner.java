package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesBirths;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.Mount;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 野兽自己的刷新：每名玩家隔一阵试一次，成了就在远处、谁也看不见的地方出一群或一只。
 * 哪片群系出哪几种写在群系标签 {@code spawns_<种>} 里；不跟着区块生成走，所以走过的老地方照样会有。
 */
final class BeastSpawner {
    static final int NEAREST = 48;
    static final int FARTHEST = 80;
    /** 床和村钟这么近就算有人住。 */
    private static final int HOME_RANGE = 48;
    /** 玩家身边这个范围里已经有野兽，就不再添。 */
    private static final double CROWD_RANGE = 96;
    private static final int TICKS_PER_SECOND = 20;
    private static final int TRIES = 12;
    private static final int SPREAD = 3;
    /** 比这更远的玩家当作看不见；原版判断活物互相看得见也只到这么远。 */
    static final int SIGHT_RANGE = 128;
    /** 落点往外这么宽都要已载入：装得下散开站的一群，再加最大的身子。不能超过一个区块宽。 */
    private static final int SITE_MARGIN = 8;
    /** 偏离视线这个角度以内都算看得见，比最宽的视野还宽一点。 */
    private static final double SIGHT_COSINE = Math.cos(Math.toRadians(75));

    private static final String HORSE = "horse";
    /** 该出野马群时，这么多成改出一匹走失的鞍马。 */
    private static final double STRAY_SHARE = 1.0 / 6;
    static final ResourceKey<LootTable> STRAY_BAGS =
            ResourceKey.create(Registries.LOOT_TABLE, WildBeastEntities.id("chests/stray_bags"));

    private final Map<UUID, Long> next = new HashMap<>();
    private final RandomGenerator random = new SplittableRandom();

    void tick(MinecraftServer server, WildBeastConfig config) {
        long now = server.getTickCount();
        if (now % TICKS_PER_SECOND != 0) {
            return;
        }
        var players = server.getPlayerList().getPlayers();
        next.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        long interval = (long) config.spawnIntervalSeconds() * TICKS_PER_SECOND;
        for (var player : players) {
            // 刚进来的随机错开，免得大家同一刻试。
            long due = next.computeIfAbsent(player.getUUID(), id -> now + random.nextLong(interval) + 1);
            if (now < due) {
                continue;
            }
            next.put(player.getUUID(), now + interval);
            ServerLevel level = player.level();
            if (random.nextDouble() < config.spawnChance() && allowed(server, player, config)) {
                find(level, player)
                        .filter(site -> random.nextDouble() < site.species().outAndAbout(level.isDarkOutside()))
                        .ifPresent(site -> appear(level, site, config));
            }
        }
    }

    static boolean allowed(MinecraftServer server, ServerPlayer player, WildBeastConfig config) {
        ServerLevel level = player.level();
        if (player.isSpectator() || !level.getGameRules().get(GameRules.SPAWN_MOBS)
                || !level.getEntitiesOfClass(WildBeast.class, player.getBoundingBox().inflate(CROWD_RANGE)).stream()
                       .allMatch(WildBeast::kept)) {
            return false;
        }
        int alive = 0;
        for (var each : server.getAllLevels()) {
            for (var type : WildBeastEntities.types().values()) {
                alive += each.getEntities(type, beast -> beast.isAlive() && !beast.kept()).size();
            }
        }
        return alive < config.maxBeasts();
    }

    static TagKey<Biome> biomes(BeastSpecies species) {
        return TagKey.create(Registries.BIOME, WildBeastEntities.id("spawns_" + species.id()));
    }

    private void appear(ServerLevel level, Site site, WildBeastConfig config) {
        if (site.species() == BeastSpecies.MOUNTAIN_WOLF) {
            spawnPack(level, site.spot(), config, random);
        } else if (site.species().kin().equals(HORSE) && random.nextDouble() < STRAY_SHARE) {
            spawnStray(level, site.spot(), config, random);
        } else {
            spawnGroup(level, site.spot(), site.species(), config, random);
        }
    }

    /** 这片群系会出的种里按份数挑一种。 */
    static Optional<BeastSpecies> pick(Holder<Biome> biome, RandomGenerator random) {
        var local = BeastSpecies.values().stream().filter(species -> biome.is(biomes(species))).toList();
        int total = local.stream().mapToInt(species -> species.herd().weight()).sum();
        if (total == 0) {
            return Optional.empty();
        }
        int left = random.nextInt(total);
        for (var species : local) {
            left -= species.herd().weight();
            if (left < 0) {
                return Optional.of(species);
            }
        }
        throw new IllegalStateException("份数加错了");
    }

    record Site(BlockPos spot, BeastSpecies species) { }

    Optional<Site> find(ServerLevel level, ServerPlayer player) {
        for (int i = 0; i < TRIES; i++) {
            BlockPos column = around(player.blockPosition(), random);
            if (!level.isPositionEntityTicking(column) || !settled(level, column)) {
                continue;
            }
            BlockPos spot = surface(level, column);
            var species = pick(level.getBiome(spot), random).orElse(null);
            if (species != null && standable(level, spot, species) && hidden(level, spot, species)
                    && !inhabited(level, spot)) {
                return Optional.of(new Site(spot, species));
            }
        }
        return Optional.empty();
    }

    /** 玩家周围一圈上随便一处。 */
    static BlockPos around(BlockPos center, RandomGenerator random) {
        double angle = random.nextDouble() * Math.TAU;
        double distance = random.nextDouble(NEAREST + 1, FARTHEST - 1);
        return center.offset((int) Math.round(Math.cos(angle) * distance), 0,
                (int) Math.round(Math.sin(angle) * distance));
    }

    /**
     * 这一块已经在内存里，读它不用等。刷新在主线程上跑，绝不能让它去等区块生成：{@code isLoaded}、
     * {@code hasChunk} 只看有没有人要这一块，还没生成完也算有，接着读方块照样停在那里等。
     */
    private static boolean present(Level level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunkNow(chunkX, chunkZ) != null;
    }

    /** 落点连同四周都已载入，找地面、量身子、一群散开站都不会碰到没载入的区块。 */
    static boolean settled(ServerLevel level, BlockPos column) {
        for (int dx = -SITE_MARGIN; dx <= SITE_MARGIN; dx += 2 * SITE_MARGIN) {
            for (int dz = -SITE_MARGIN; dz <= SITE_MARGIN; dz += 2 * SITE_MARGIN) {
                if (!present(level, SectionPos.blockToSectionCoord(column.getX() + dx),
                        SectionPos.blockToSectionCoord(column.getZ() + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static BlockPos surface(ServerLevel level, BlockPos column) {
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
    }

    private static boolean standable(ServerLevel level, BlockPos spot, BeastSpecies species) {
        var type = WildBeastEntities.type(species);
        return SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, spot, type)
                && level.noCollision(type.getSpawnAABB(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5));
    }

    /** 离每个玩家都够远，而且没有谁正看得见。 */
    static boolean hidden(ServerLevel level, BlockPos spot, BeastSpecies species) {
        Vec3 middle = Vec3.atBottomCenterOf(spot).add(0, species.shape().height(), 0);
        for (var player : level.players()) {
            if (!player.isSpectator() && (player.distanceToSqr(middle) < NEAREST * NEAREST || sees(player, middle))) {
                return false;
            }
        }
        return true;
    }

    /** 太远、背对着、隔着东西，或者中间有没载入的区块，都算看不见。 */
    static boolean sees(LivingEntity viewer, Vec3 point) {
        Vec3 eye = viewer.getEyePosition();
        if (eye.distanceToSqr(point) > SIGHT_RANGE * SIGHT_RANGE
                || viewer.getLookAngle().dot(point.subtract(eye).normalize()) < SIGHT_COSINE
                || !clearOfGaps(viewer.level(), eye, point)) {
            return false;
        }
        return viewer.level().clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                viewer)).getType() == HitResult.Type.MISS;
    }

    /** 视线经过的区块全都已载入。走法和 {@code clip} 用的是同一个，一格不差。 */
    private static boolean clearOfGaps(Level level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> present(world,
                SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))
                        ? null : Boolean.FALSE, world -> Boolean.TRUE);
    }

    /** 附近有床或村钟。只查已载入的区块：没载入的要当场读盘。 */
    static boolean inhabited(ServerLevel level, BlockPos spot) {
        var homes = level.getPoiManager();
        return ChunkPos.rangeClosed(ChunkPos.containing(spot), HOME_RANGE / SectionPos.SECTION_SIZE)
                .filter(chunk -> present(level, chunk.x(), chunk.z()))
                .flatMap(chunk -> homes.getInChunk(type -> type.is(PoiTypes.HOME) || type.is(PoiTypes.MEETING),
                        chunk, PoiManager.Occupancy.ANY))
                .anyMatch(home -> home.getPos().closerThan(spot, HOME_RANGE));
    }

    /** 出一群山狼：年岁最大的领头。 */
    static List<MountainWolf> spawnPack(ServerLevel level, BlockPos center, WildBeastConfig config,
                                        RandomGenerator random) {
        var pack = spawnGroup(level, center, BeastSpecies.MOUNTAIN_WOLF, config, random).stream()
                .map(MountainWolf.class::cast).toList();
        pack.stream().max(Comparator.comparingDouble(BeastSpawner::age)).ifPresent(leader -> {
            var membership = new BeastPack(UUID.randomUUID(), leader.getUUID(), pack.size());
            pack.forEach(wolf -> wolf.join(membership));
        });
        return pack;
    }

    /** 出一群或一只：各自抽档，真炁的最多一只。 */
    static List<WildBeast> spawnGroup(ServerLevel level, BlockPos center, BeastSpecies species,
                                      WildBeastConfig config, RandomGenerator random) {
        int size = random.nextInt(species.herd().least(), species.herd().most() + 1);
        var group = new ArrayList<WildBeast>();
        boolean master = false;
        for (int i = 0; i < size; i++) {
            HumanoidTier tier = WildBeastsFabric.naturalTier(config, random);
            if (tier == HumanoidTier.TRUE_QI && master) {
                tier = HumanoidTier.WANDERING_QI;
            }
            master |= tier == HumanoidTier.TRUE_QI;
            var beast = spawn(level, place(level, center, species, i, random), species, tier, random);
            if (beast != null) {
                group.add(beast);
            }
        }
        for (var company : species.company()) {
            var other = BeastSpecies.of(WildBeastContent.NAMESPACE + ":" + company.species()).orElseThrow();
            int count = random.nextInt(company.least(), company.most() + 1);
            for (int i = 0; i < count; i++) {
                var beast = spawn(level, place(level, center, other, i + 1, random), other,
                        WildBeastsFabric.naturalTier(config, random), random);
                if (beast != null) {
                    group.add(beast);
                }
            }
        }
        return group;
    }

    /** 野马出没的地方偶尔是一匹走失的鞍马：没了主人，鞍还在背上。 */
    static Optional<Steed> spawnStray(ServerLevel level, BlockPos spot, WildBeastConfig config,
                                      RandomGenerator random) {
        record Choice(BeastSpecies species, Mount.Stray stray) { }
        var choices = BeastSpecies.values().stream().flatMap(species -> species.mount().stream()
                .flatMap(mount -> mount.strays().stream()).map(stray -> new Choice(species, stray))).toList();
        int left = random.nextInt(choices.stream().mapToInt(choice -> choice.stray().weight()).sum());
        for (var choice : choices) {
            left -= choice.stray().weight();
            if (left < 0) {
                var beast = spawn(level, spot, choice.species(), WildBeastsFabric.naturalTier(config, random), random);
                if (!(beast instanceof Steed steed)) {
                    return Optional.empty();
                }
                steed.stray(choice.stray().tack());
                if (Tack.ESCORT.on(steed.tack())) {
                    level.getServer().reloadableRegistries().getLootTable(STRAY_BAGS).fill(steed.bags(),
                            new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, steed.position())
                                    .create(LootContextParamSets.CHEST), random.nextLong());
                }
                return Optional.of(steed);
            }
        }
        throw new IllegalStateException("份数加错了");
    }

    private static BlockPos place(ServerLevel level, BlockPos center, BeastSpecies species, int index,
                                  RandomGenerator random) {
        if (index == 0) {
            return center;
        }
        BlockPos near = center.offset(random.nextInt(-SPREAD, SPREAD + 1), 0, random.nextInt(-SPREAD, SPREAD + 1));
        BlockPos spot = surface(level, near);
        return Math.abs(spot.getY() - center.getY()) <= SPREAD && standable(level, spot, species)
                && hidden(level, spot, species) ? spot : center;
    }

    private static WildBeast spawn(ServerLevel level, BlockPos spot, BeastSpecies species, HumanoidTier tier,
                                   RandomGenerator random) {
        var beast = WildBeastEntities.type(species).create(level, EntitySpawnReason.NATURAL);
        if (beast == null) {
            return null;
        }
        beast.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360, 0);
        beast.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.NATURAL, null);
        HumanoidSpeciesBirths.birth(beast, tier);
        return level.addFreshEntity(beast) ? beast : null;
    }

    private static double age(WildBeast beast) {
        return VanillaDamageFabric.inspectBody(beast).map(body -> body.getVitality().getAgeSeconds()).orElse(0.0);
    }
}
