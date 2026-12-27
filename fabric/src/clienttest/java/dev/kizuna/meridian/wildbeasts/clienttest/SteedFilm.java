package dev.kizuna.meridian.wildbeasts.clienttest;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.kizuna.meridian.wildbeasts.fabric.BeastAct;
import dev.kizuna.meridian.wildbeasts.fabric.Steed;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeastEntities;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 实拍：所有的马排队照相、四套鞍具，再由本地玩家按真键骑上去走、小跑、奔、跳栏、扬蹄。只在 -PbeastFilm=horse 时跑。 */
public final class SteedFilm implements FabricClientGameTest {
    /** 离栏多远松跳键：一段定长，再加几刻的路。 */
    private static final double TAKEOFF = 1.2;
    private static final int TAKEOFF_STEPS = 4;
    /** 原版跳条十刻蓄满，再按着反而往回掉。 */
    private static final int CHARGE_TICKS = 10;
    private static final int SETTLE = 20;
    private static final int ROW = 7;
    private static final int MOUNT_LIMIT = 20;
    private static final int GO_TICKS = 150;
    private static final int GALLOP_FROM = 80;
    private static final int RUN_TICKS = 70;
    private static final int REAR_TAIL = 14;

    /** 机位。 */
    public record View(Vec3 eye, float yaw, float pitch) { }

    private static Supplier<View> camera = () -> null;
    /** 上马时地面的高度。 */
    private static double ground;

    public static View view() {
        return camera.get();
    }

    static boolean only() {
        return System.getProperty("meridian.wild_beasts.film", "").equals("horse");
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!only()) {
            return;
        }
        context.getInput().resizeWindow(1280, 720);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            for (String rule : new String[] {"gamerule spawn_mobs false", "gamerule advance_time false",
                "time set 3000", "weather clear", "gamemode creative @a", "kill @e[type=!player]"}) {
                world.getServer().runCommand(rule);
            }
            context.runOnClient(client -> {
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            lineUp(context, world);
            tack(context, world);
            ride(context, world, "chitu", "official");
            ride(context, world, "junma", "barding");
            ride(context, world, "aijiao", "plain");
        } finally {
            camera = () -> null;
        }
    }

    private static void lineUp(ClientGameTestContext context, TestSingleplayerContext world) {
        var horses = BeastSpecies.values().stream().filter(species -> species.kin().equals("horse")).toList();
        for (int from = 0; from < horses.size(); from += ROW) {
            var row = horses.subList(from, Math.min(from + ROW, horses.size()));
            for (float yaw : new float[] {90, 215}) {
                stand(world, row, row.stream().map(species -> "").toList(), yaw);
                context.waitTicks(SETTLE * 2);
                context.takeScreenshot("horses_%02d_%s".formatted(from / ROW, yaw == 90 ? "side" : "front"));
            }
        }
    }

    private static void tack(ClientGameTestContext context, TestSingleplayerContext world) {
        for (String id : List.of("chitu", "junma", "aijiao")) {
            var kinds = species(id).mount().orElseThrow().tack();
            for (float yaw : new float[] {90, 215}) {
                stand(world, kinds.stream().map(kind -> species(id)).toList(), kinds, yaw);
                context.waitTicks(SETTLE * 2);
                context.takeScreenshot("tack_" + id + (yaw == 90 ? "_side" : "_front"));
            }
        }
    }

    /** 一排站好，机位在正前方；鞍具留空就是光背。 */
    private static void stand(TestSingleplayerContext world, List<BeastSpecies> row, List<String> kinds, float yaw) {
        double gap = yaw == 90 ? 3 : 2.2;
        Vec3 middle = world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            clear(player);
            for (int i = 0; i < row.size(); i++) {
                Vec3 at = player.position().add((row.size() - 1) * gap / 2 - i * gap, 0, 12);
                var mob = put(player, row.get(i), at, yaw);
                if (mob instanceof Steed steed && !kinds.get(i).isEmpty()) {
                    steed.dress(List.of(kinds.get(i)));
                }
                mob.setNoAi(true);
            }
            return player.position().add(0, 0, 12);
        });
        // 玩家站在十二格外，机位不能退到他身后。
        double back = Math.clamp(row.size() * gap * 0.62, 6, 10.5);
        camera = () -> looking(middle.add(0, 2.2, -back), middle.add(0, 1, 0));
    }

    private static void ride(ClientGameTestContext context, TestSingleplayerContext world, String id, String kind) {
        String name = id + "/";
        mount(context, world, id, kind);
        // 一口气：走一秒、小跑、按住疾跑奔起来。
        follow(new Vec3(4.4, 1.7, 0.7));
        context.getInput().holdKey(options -> options.keyUp);
        roll(context, name + "go_side", GALLOP_FROM);
        expect(context, Steed.Pace.TROT);
        context.getInput().holdKey(options -> options.keySprint);
        roll(context, name + "go_side", GO_TICKS - GALLOP_FROM, GALLOP_FROM);
        expect(context, Steed.Pace.RUN);
        follow(new Vec3(-2.2, 1.8, 4.3));
        roll(context, name + "run_front", RUN_TICKS);
        expect(context, Steed.Pace.RUN);
        release(context);

        mount(context, world, id, kind);
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            for (int x = -2; x <= 2; x++) {
                var bar = player.getVehicle().blockPosition().offset(x, 0, 22);
                // 栅栏挡一格半，只有名马过得去；别的跳盖着毯子的草垛，比一格略高，迈不上去。
                boolean famous = id.equals("chitu");
                player.level().setBlockAndUpdate(bar, (famous ? Blocks.OAK_FENCE : Blocks.HAY_BLOCK).defaultBlockState());
                if (!famous) {
                    player.level().setBlockAndUpdate(bar.above(), Blocks.MOSS_CARPET.defaultBlockState());
                }
            }
            return true;
        });
        double fence = context.computeOnClient(client -> client.player.getVehicle().getZ()) + 22;
        follow(new Vec3(6.5, 1.8, 1));
        context.getInput().holdKey(options -> options.keyUp);
        context.getInput().holdKey(options -> options.keySprint);
        leap(context, name + "jump_side", fence);
        release(context);

        for (Vec3 eye : List.of(new Vec3(4.2, 1.7, 0.5), new Vec3(-2.5, 1.8, 3.8))) {
            mount(context, world, id, kind);
            follow(eye);
            context.getInput().holdKey(options -> options.keyJump);
            context.waitTicks(3);
            context.getInput().releaseKey(options -> options.keyJump);
            int ticks = (int) Math.ceil(BeastAct.REAR.seconds(species(id)) * 20) + REAR_TAIL;
            roll(context, name + (eye.x > 0 ? "rear_side" : "rear_front"), ticks / 3);
            if (context.computeOnClient(client -> steed(client).act()) != BeastAct.REAR) {
                throw new AssertionError(id + " 站着按跳没有扬蹄");
            }
            roll(context, name + (eye.x > 0 ? "rear_side" : "rear_front"), ticks - ticks / 3, ticks / 3);
            release(context);
        }
        world.getServer().computeOnServer(host -> {
            player(host).stopRiding();
            return true;
        });
    }

    /** 栏前先蓄满跳键再松开，快马松得早些；跳过去了才算数。 */
    private static void leap(ClientGameTestContext context, String name, double fence) {
        boolean held = false;
        boolean released = false;
        for (int i = 0; i < GO_TICKS; i++) {
            shoot(context, name, i);
            context.waitTick();
            double left = fence - context.computeOnClient(client -> client.player.getVehicle().getZ());
            double step = context.computeOnClient(client ->
                    client.player.getVehicle().getZ() - client.player.getVehicle().zo);
            double takeoff = TAKEOFF + step * TAKEOFF_STEPS;
            if (!held && left < takeoff + step * CHARGE_TICKS) {
                context.getInput().holdKey(options -> options.keyJump);
                held = true;
            } else if (held && !released && left < takeoff) {
                context.getInput().releaseKey(options -> options.keyJump);
                released = true;
            }
            if (left < -6) {
                return;
            }
        }
        throw new AssertionError(name + " 没跳过栏");
    }

    /** 牵一匹站好，玩家走到旁边看着它按使用键，骑上去才往下拍。 */
    private static void mount(ClientGameTestContext context, TestSingleplayerContext world, String id, String kind) {
        camera = () -> null;
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = player(host);
            player.stopRiding();
            clear(player);
            // 每段都换一块没跑过的地方，免得撞上前一段的栏。
            player.teleportTo(Math.floor(player.getX()) + 12.5, player.getY(), Math.floor(player.getZ()) + 0.5);
            var steed = (Steed) put(player, species(id), player.position().add(1.8, 0, 0), 0);
            steed.setNoAi(false);
            steed.dress(List.of(kind));
            return true;
        });
        context.waitTicks(SETTLE);
        context.runOnClient(client -> {
            client.options.setCameraType(CameraType.FIRST_PERSON);
            var steed = nearest(client);
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES, steed.position().add(0, steed.getBbHeight() * 0.7, 0));
        });
        context.waitTicks(2);
        context.getInput().pressKey(options -> options.keyUse);
        for (int i = 0; !context.computeOnClient(client -> client.player.getVehicle() instanceof Steed); i++) {
            if (i > MOUNT_LIMIT) {
                context.takeScreenshot("cannot_mount_" + id);
                throw new AssertionError(id + " 穿着 " + kind + " 骑不上去");
            }
            context.waitTick();
        }
        context.runOnClient(client -> {
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            client.player.setYRot(0);
            client.player.setXRot(0);
            ground = client.player.getVehicle().getY();
        });
        context.waitTicks(SETTLE);
    }

    private static void release(ClientGameTestContext context) {
        context.getInput().releaseKey(options -> options.keySprint);
        context.getInput().releaseKey(options -> options.keyUp);
        context.waitTicks(2);
    }

    private static void expect(ClientGameTestContext context, Steed.Pace pace) {
        var seen = context.computeOnClient(client -> steed(client).pace());
        if (seen != pace) {
            throw new AssertionError("该是 " + pace + "，在 " + seen);
        }
    }

    /** 机位跟着马走：offset 是相对马的左、上、前。 */
    private static void follow(Vec3 offset) {
        camera = () -> {
            var client = Minecraft.getInstance();
            if (client.player == null || client.player.getVehicle() == null) {
                return null;
            }
            Vec3 at = client.player.getVehicle().position();
            // 跳起来的时候机位不跟着上下，好看出离地多高。
            Vec3 floor = new Vec3(at.x, ground, at.z);
            return looking(floor.add(offset), floor.add(0, 1.4, 0));
        };
    }

    private static View looking(Vec3 eye, Vec3 target) {
        Vec3 way = target.subtract(eye);
        return new View(eye, (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90,
                (float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    private static void roll(ClientGameTestContext context, String name, int ticks) {
        roll(context, name, ticks, 0);
    }

    private static void roll(ClientGameTestContext context, String name, int ticks, int from) {
        for (int i = 0; i < ticks; i++) {
            shoot(context, name, from + i);
            context.waitTick();
        }
    }

    /** 存一帧，另记一行：第几帧、哪一档、每秒几格、离地多高、骑手离马多高。 */
    private static void shoot(ClientGameTestContext context, String name, int index) {
        Path directory = FabricLoader.getInstance().getGameDir().resolve("film").resolve(name);
        context.runOnClient(client -> {
            try {
                Files.createDirectories(directory);
                var steed = steed(client);
                Files.writeString(directory.resolve("log.txt"), "%d %s %s %.2f %.2f %.2f%n".formatted(index, steed.pace(),
                        steed.act(), Math.hypot(steed.getX() - steed.xo, steed.getZ() - steed.zo) * 20, steed.getY(),
                        client.player.getY() - steed.getY()), java.nio.file.StandardOpenOption.CREATE,
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
            capture(client, directory.resolve("%04d.png".formatted(index)));
        });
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

    private static Steed steed(Minecraft client) {
        if (client.player.getVehicle() instanceof Steed steed) {
            return steed;
        }
        throw new AssertionError("骑手掉下来了");
    }

    private static Steed nearest(Minecraft client) {
        return client.level.getEntitiesOfClass(Steed.class, client.player.getBoundingBox().inflate(4)).getFirst();
    }

    private static BeastSpecies species(String id) {
        return BeastSpecies.of(WildBeastContent.NAMESPACE + ":" + id).orElseThrow();
    }

    private static ServerPlayer player(MinecraftServer host) {
        return host.getPlayerList().getPlayers().getFirst();
    }

    private static Mob put(ServerPlayer player, BeastSpecies species, Vec3 at, float yaw) {
        Mob mob = WildBeastEntities.type(species).create(player.level(), EntitySpawnReason.COMMAND);
        mob.snapTo(at.x, at.y, at.z, yaw, 0);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        player.level().addFreshEntity(mob);
        return mob;
    }

    private static void clear(ServerPlayer player) {
        player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(120)).forEach(Mob::discard);
    }
}
