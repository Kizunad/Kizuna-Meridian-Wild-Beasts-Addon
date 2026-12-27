package dev.kizuna.meridian.wildbeasts.clienttest;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesBirths;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.wildbeasts.fabric.BeastAct;
import dev.kizuna.meridian.wildbeasts.fabric.Bird;
import dev.kizuna.meridian.wildbeasts.fabric.Snake;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeast;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeastEntities;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeastItems;
import dev.kizuna.meridian.wildbeasts.server.AvianBuild;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild;
import dev.kizuna.meridian.wildbeasts.server.SerpentBuild;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** 实拍：玩家旁观、不入画，每种兽和原版狼同框，三档并排各拍一张。一刻一帧存进运行目录的 film/，由脚本拼成 mp4。 */
public final class BeastFilm implements FabricClientGameTest {
    /** 录像很占地方：FULL 里的种全部动作都拍（一种两三千帧），BRIEF 里的只拍走、奔或飞、两个招牌动作。换批次就改这里。 */
    private static final List<String> FULL = List.of();
    private static final Map<String, List<BeastAct>> BRIEF = Map.of();
    /** 只补一段侧面跑：凡兽看跑得直不直，异兽个头大、看脚滑不滑。 */
    private static final Map<String, List<HumanoidTier>> RUNS = Map.of(
            "horse", List.of(HumanoidTier.MORTAL),
            "bear", List.of(HumanoidTier.MORTAL, HumanoidTier.TRUE_QI),
            "leopard", List.of(HumanoidTier.TRUE_QI),
            "tiger", List.of(HumanoidTier.TRUE_QI),
            "mountain_wolf", List.of(HumanoidTier.TRUE_QI));
    /** 开着部位箱走一趟，看腿箱盖不盖得住迈出去的腿。 */
    private static final List<String> BOXED = List.of();
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final int SETTLE = 20;
    /** 物品栏一次摆得下几格。 */
    private static final int PAGE = 36;
    private static final int TAIL = 8;
    private static final int HUNT_TICKS = 260;
    private static final int FLIGHT_TICKS = 420;
    private static final int BRIEF_FLIGHT_TICKS = 140;
    private static final int GUARD_TICKS = 160;
    private static final float PITCH = 14;
    /** 跟拍鸟用长焦，不然飞高了只剩一个点。 */
    private static final int WIDE = 70;
    private static final int LONG = 35;
    private static final double SIDE = 90;
    private static final double OBLIQUE = 145;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (SteedFilm.only() || GoodsFilm.only()) {
            return;
        }
        context.getInput().resizeWindow(WIDTH, HEIGHT);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            for (String rule : new String[] {"gamerule spawn_mobs false", "gamerule advance_time false",
                "time set 3000", "weather clear", "gamemode creative @a", "kill @e[type=!player]"}) {
                world.getServer().runCommand(rule);
            }
            guide(context, world);
            context.runOnClient(client -> {
                client.options.setCameraType(CameraType.FIRST_PERSON);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            world.getServer().computeOnServer(host -> {
                ServerPlayer player = player(host);
                player.teleportTo(Math.floor(player.getX()) + 0.5, player.getY(), Math.floor(player.getZ()) + 0.5);
                player.forceSetRotation(0, false, PITCH, false);
                return true;
            });
            world.getServer().runCommand("gamemode spectator @a");
            // 先把每种的静态图拍齐，录像慢，中途断了也有东西看。
            for (var species : BeastSpecies.values()) {
                if (!species.egg() || breed(species)) {
                    continue; // 各种马在 SteedFilm 里拍
                }
                ranks(context, world, species);
            }
            for (var species : BeastSpecies.values()) {
                for (var tier : RUNS.getOrDefault(species.id(), List.of())) {
                    stride(context, world, species, tier, tier == HumanoidTier.MORTAL ? "run_side" : "run_side_true",
                            new Vec3(7, 0, 5.5), new Vec3(-9, 0, 5.5), 1.6, 50);
                }
                if (BOXED.contains(species.id())) {
                    boxed(context, world, species);
                }
                if (FULL.contains(species.id())) {
                    film(context, world, species);
                } else if (BRIEF.containsKey(species.id())) {
                    brief(context, world, species);
                }
            }
        }
    }

    private static void boxed(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().runCommand("time set 3000");
        hitboxes(context);
        stride(context, world, species, "boxes_walk", new Vec3(4, 0, 4), new Vec3(-7, 0, 4), 0.8, 70);
        stride(context, world, species, "boxes_run", new Vec3(6, 0, 5), new Vec3(-9, 0, 5), 1.6, 45);
        hitboxes(context);
    }

    private static void hitboxes(ClientGameTestContext context) {
        context.runOnClient(client -> client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES));
    }

    private static void brief(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().runCommand("time set 3000");
        stride(context, world, species, "walk_side", new Vec3(4, 0, 5), new Vec3(-7, 0, 5), 0.8, 80);
        switch (species.build()) {
            case AvianBuild bird -> takeoff(context, world, species);
            case SerpentBuild snake -> { }
            case QuadrupedBuild quadruped ->
                    stride(context, world, species, "run_side", new Vec3(7, 0, 5.5), new Vec3(-9, 0, 5.5), 1.6, 50);
        }
        for (BeastAct act : BRIEF.get(species.id())) {
            if (!act.knownTo(species)) {
                throw new IllegalStateException(species.id() + " 没有 " + act);
            }
            act(context, world, species, act, act.name().toLowerCase(Locale.ROOT) + "_front", OBLIQUE);
        }
    }

    private static void takeoff(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            put(player, WildBeastEntities.type(species), new Vec3(0, 0, 6), 90);
            return true;
        });
        context.waitTicks(SETTLE);
        world.getServer().computeOnServer(host -> {
            ((Bird) beast(player(host))).takeOff();
            return true;
        });
        follow(context, species.id() + "/flight", BRIEF_FLIGHT_TICKS);
    }

    private static void film(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().runCommand("time set 3000");
        stride(context, world, species, "walk_side", new Vec3(5, 0, 5), new Vec3(-7, 0, 5), 0.8, 110);
        switch (species.build()) {
            case AvianBuild bird -> flight(context, world, species);
            case SerpentBuild snake -> guard(context, world, species);
            case QuadrupedBuild quadruped -> run(context, world, species);
        }
        for (BeastAct act : BeastAct.values()) {
            // 不还手的鸟没有撕啄这一招，同一段剪辑算探食，只拍一遍。
            boolean twice = act == BeastAct.PECK && species.moves().isEmpty()
                    || act == BeastAct.FORAGE && !species.moves().isEmpty();
            if (act.knownTo(species) && !twice) {
                String name = act.name().toLowerCase(Locale.ROOT);
                act(context, world, species, act, name + "_side", SIDE);
                act(context, world, species, act, name + "_front", OBLIQUE);
            }
        }
        if (species.build() instanceof QuadrupedBuild) {
            hunt(context, world, species);
        }
    }

    /** 起飞、盘旋、落下，再扑一只兔子（不还手的鸟改成挨了打飞走）；镜头一直跟着鸟。全是它自己飞的。 */
    private static void flight(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            put(player, WildBeastEntities.type(species), new Vec3(0, 0, 6), 90);
            return true;
        });
        context.waitTicks(SETTLE);
        world.getServer().computeOnServer(host -> {
            ((Bird) beast(player(host))).takeOff();
            return true;
        });
        follow(context, species.id() + "/flight", FLIGHT_TICKS);
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            Mob prey = put(player, EntityTypes.RABBIT, new Vec3(0, 0, 5), 0);
            prey.setNoAi(true);
            prey.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
            prey.setHealth(60);
            var bird = (Bird) put(player, WildBeastEntities.type(species), new Vec3(4, 0, 9), 180);
            if (species.moves().isEmpty()) {
                bird.setLastHurtByMob(prey);
            } else {
                bird.setTarget(prey);
            }
            return true;
        });
        follow(context, species.id() + (species.moves().isEmpty() ? "/startled" : "/hunt"), FLIGHT_TICKS);
    }

    /** 拐着弯游一段；一个村民走到跟前，它盘起来咝叫、咬；再自己去抓一只兔子。 */
    private static void guard(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            put(player, WildBeastEntities.type(species), new Vec3(2, 0, 2.5), 90);
            return true;
        });
        context.waitTicks(SETTLE);
        for (Vec3 to : List.of(new Vec3(-1, 0, 2.5), new Vec3(-1, 0, 5), new Vec3(2, 0, 5))) {
            world.getServer().computeOnServer(host -> {
                Vec3 goal = player(host).position().add(to);
                return beast(player(host)).getNavigation().moveTo(goal.x, goal.y, goal.z, 0.9);
            });
            follow(context, species.id() + "/turning_" + (int) to.x + "_" + (int) to.z, 50);
        }
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            boolean giant = species.moves().size() > 1;
            Mob foe = put(player, EntityTypes.VILLAGER, new Vec3(giant ? -1.2 : -0.8, 0, giant ? 5 : 3), -90);
            foe.setNoAi(true);
            foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            foe.setHealth(200);
            var snake = (Snake) put(player, WildBeastEntities.type(species),
                    new Vec3(giant ? 1.4 : 0.5, 0, giant ? 5 : 3), 0);
            snake.setLastHurtByMob(foe);
            return true;
        });
        roll(context, species.id() + "/guard", GUARD_TICKS);
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            Mob prey = put(player, EntityTypes.RABBIT, new Vec3(-1.5, 0, 3), 0);
            prey.setNoAi(true);
            ((Snake) put(player, WildBeastEntities.type(species), new Vec3(3, 0, 4), 90)).setTarget(prey);
            return true;
        });
        roll(context, species.id() + "/hunt", GUARD_TICKS);
    }

    private static void run(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        stride(context, world, species, "run_side", new Vec3(7, 0, 5.5), new Vec3(-9, 0, 5.5), 1.6, 60);
        stride(context, world, species, "run_front", new Vec3(4, 0, 16), new Vec3(-3, 0, 1.5), 1.6, 70);
    }

    /** 命令生的凡兽、通炁、异兽并排站着，侧面一张、迎面一张。 */
    private static void ranks(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        for (float yaw : new float[] {(float) SIDE, 180}) {
            world.getServer().computeOnServer(host -> {
                ServerPlayer player = player(host);
                clear(player);
                put(player, EntityTypes.WOLF, new Vec3(6, 0, 6.5), yaw).setNoAi(true);
                int index = 0;
                for (var tier : HumanoidTier.values()) {
                    var beast = WildBeastEntities.type(species).create(player.level(), EntitySpawnReason.COMMAND);
                    Vec3 at = player.position().add(3.2 - index++ * 3.6, 0, 6.5);
                    beast.snapTo(at.x, at.y, at.z, yaw, 0);
                    beast.setYBodyRot(yaw);
                    beast.setYHeadRot(yaw);
                    HumanoidSpeciesBirths.birth(beast, tier);
                    beast.setNoAi(true);
                    player.level().addFreshEntity(beast);
                }
                return true;
            });
            context.waitTicks(SETTLE * 2);
            context.takeScreenshot("ranks_" + species.id() + (yaw == 180 ? "_front" : "_side"));
        }
    }

    /** 同一种兽里的一个品种，不是单独一种。 */
    private static boolean breed(BeastSpecies species) {
        return !species.kin().equals(species.id());
    }

    /** 图鉴页和物品栏里的图标。 */
    private static void guide(ClientGameTestContext context, TestSingleplayerContext world) {
        var items = new ArrayList<Item>();
        for (var species : BeastSpecies.values()) {
            if (species.egg()) {
                items.add(WildBeastEntities.egg(species));
            }
        }
        items.addAll(WildBeastItems.all());
        items.addAll(WildBeastItems.tack());
        for (int page = 0; page * PAGE < items.size(); page++) {
            int first = page * PAGE;
            world.getServer().computeOnServer(host -> {
                var inventory = player(host).getInventory();
                for (int slot = 0; slot < PAGE; slot++) {
                    inventory.setItem(slot, first + slot < items.size() ? new ItemStack(items.get(first + slot)) : ItemStack.EMPTY);
                }
                return true;
            });
            context.waitTicks(SETTLE);
            context.takeScreenshot("icons_" + (page + 1));
        }
        world.getServer().runCommand("dialog show @a meridian_wild_beasts:beast_guide");
        context.waitTicks(SETTLE);
        context.takeScreenshot("guide");
        for (var species : BeastSpecies.values()) {
            if (!species.egg() || breed(species)) {
                continue; // 各种马合用马那一页
            }
            world.getServer().runCommand("dialog show @a meridian_wild_beasts:guide/" + species.id());
            context.waitTicks(SETTLE);
            context.takeScreenshot("guide_" + species.id());
        }
        context.runOnClient(client -> client.gui.setScreen(null));
        world.getServer().runCommand("clear @a");
        context.waitTicks(SETTLE);
    }

    private static void stride(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species,
                               String name, Vec3 from, Vec3 to, double speed, int ticks) {
        stride(context, world, species, HumanoidTier.MORTAL, name, from, to, speed, ticks);
    }

    private static void stride(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species,
                               HumanoidTier tier, String name, Vec3 from, Vec3 to, double speed, int ticks) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            // 它自己的主意（闲逛、跟群、起飞）会顶掉这条路，一放下就收走。
            put(player, EntityTypes.WOLF, new Vec3(3.5, 0, 8), -110).setNoAi(true);
            put(player, WildBeastEntities.type(species), from, 90, tier).removeAllGoals(own -> true);
            return true;
        });
        context.waitTicks(SETTLE);
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            Vec3 goal = player.position().add(to);
            return beast(player).getNavigation().moveTo(goal.x, goal.y, goal.z, speed);
        });
        roll(context, species.id() + "/" + name, ticks);
    }

    private static void act(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species,
                            BeastAct act, String name, double yaw) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            put(player, EntityTypes.WOLF, new Vec3(3.4, 0, 4.5), -110).setNoAi(true);
            double near = species.build() instanceof AvianBuild ? 1.8 : Math.max(3, species.shape().width() * 2.8);
            put(player, WildBeastEntities.type(species), new Vec3(0, 0, near), (float) yaw).setNoAi(true);
            return true;
        });
        context.waitTicks(SETTLE);
        world.getServer().computeOnServer(host -> {
            WildBeast beast = beast(player(host));
            if (act == BeastAct.DEATH) {
                beast.kill(host.overworld());
            } else {
                beast.act(act);
            }
            return true;
        });
        roll(context, species.id() + "/" + name, (int) Math.ceil(act.seconds(species) * 20) + TAIL);
    }

    /** 夜里打一个村民：山狼三只，独行的一只。不摆拍，全是它们自己打的主意。 */
    private static void hunt(ClientGameTestContext context, TestSingleplayerContext world, BeastSpecies species) {
        world.getServer().runCommand("time set 13500");
        // 天是真的黑，只给镜头加夜视，不然看不清。
        world.getServer().runCommand("effect give @a minecraft:night_vision infinite 0 true");
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            Mob prey = put(player, EntityTypes.VILLAGER, new Vec3(-0.5, 0, 5), 0);
            prey.setNoAi(true);
            int side = species.herd().most() > 1 ? 1 : 0;
            for (int i = -side; i <= side; i++) {
                ((WildBeast) put(player, WildBeastEntities.type(species), new Vec3(i * 4, 0, 17), 180))
                        .setTarget(prey);
            }
            return true;
        });
        context.waitTicks(2);
        roll(context, species.id() + "/night_hunt", HUNT_TICKS);
        world.getServer().runCommand("effect clear @a");
    }

    /** 拍一段，每刻把镜头转向离得最近的那只兽。 */
    private static void follow(ClientGameTestContext context, String name, int ticks) {
        context.runOnClient(client -> client.options.fov().set(LONG));
        roll(context, name, ticks, client -> client.level.getEntitiesOfClass(WildBeast.class,
                client.player.getBoundingBox().inflate(60)).stream().findFirst().ifPresent(beast ->
                client.player.lookAt(EntityAnchorArgument.Anchor.EYES, beast.position().add(0, 0.4, 0))));
        context.runOnClient(client -> {
            client.options.fov().set(WIDE);
            level(client);
        });
    }

    private static void roll(ClientGameTestContext context, String name, int ticks) {
        roll(context, name, ticks, BeastFilm::level);
    }

    /** 视角摆回正前方；上一段可能抬头跟着鸟。 */
    private static void level(Minecraft client) {
        client.player.absSnapRotationTo(0, PITCH);
    }

    private static void roll(ClientGameTestContext context, String name, int ticks, Consumer<Minecraft> aim) {
        Path directory = FabricLoader.getInstance().getGameDir().resolve("film").resolve(name);
        try {
            Files.createDirectories(directory);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        for (int i = 0; i < ticks; i++) {
            Path frame = directory.resolve("%04d.png".formatted(i));
            context.runOnClient(client -> {
                aim.accept(client);
                capture(client, frame);
            });
            context.waitTick();
        }
    }

    /** 把当前画面重画一遍再存，世界不多走一刻，相邻两帧就是相邻两刻。 */
    private static void capture(Minecraft client, Path path) {
        var renderer = client.gameRenderer;
        var target = renderer.mainRenderTarget();
        renderer.update(DeltaTracker.ONE);
        renderer.extract(DeltaTracker.ONE, true);
        renderer.render(DeltaTracker.ONE, true);
        RenderSystem.getDevice().createCommandEncoder().submit();
        Screenshot.takeScreenshot(target, image -> {
            try (image) {
                image.writeToFile(path);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    private static ServerPlayer player(MinecraftServer host) {
        return host.getPlayerList().getPlayers().getFirst();
    }

    private static WildBeast beast(ServerPlayer player) {
        return player.level().getEntitiesOfClass(WildBeast.class, player.getBoundingBox().inflate(40)).getFirst();
    }

    private static Mob put(ServerPlayer player, EntityType<? extends Mob> type, Vec3 offset, float yaw) {
        // 哪一档本来是随机的；录像里不另说就用凡兽，同一种前后一个样。
        return put(player, type, offset, yaw, HumanoidTier.MORTAL);
    }

    private static Mob put(ServerPlayer player, EntityType<? extends Mob> type, Vec3 offset, float yaw,
                           HumanoidTier tier) {
        Mob mob = type.create(player.level(), EntitySpawnReason.COMMAND);
        Vec3 at = player.position().add(offset);
        mob.snapTo(at.x, at.y, at.z, yaw, 0);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        if (mob instanceof WildBeast) {
            HumanoidSpeciesBirths.birth(mob, tier);
        }
        player.level().addFreshEntity(mob);
        return mob;
    }

    private static void clear(ServerPlayer player) {
        // 连掉在地上的东西一起收，不然挡镜头。
        player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40),
                entity -> !(entity instanceof Player)).forEach(Entity::discard);
    }
}
