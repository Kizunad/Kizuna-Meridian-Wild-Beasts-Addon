package dev.kizuna.meridian.wildbeasts.clienttest;

import dev.kizuna.meridian.wildbeasts.fabric.BeastAct;
import dev.kizuna.meridian.wildbeasts.fabric.MountainWolf;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeastEntities;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** 山狼和原版狼、玩家同框：站着的侧面与正面、部位箱、走和奔。只摆场景拍图，不比对像素。 */
public final class WolfClientTest implements FabricClientGameTest {
    private static final int SETTLE = 30;
    private static final int STRIDE_SHOTS = 4;
    private static final int ACT_SHOTS = 4;
    private static final int APPROACH_LIMIT = 200;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.getInput().resizeWindow(1280, 720);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            var server = world.getServer();
            for (String rule : new String[] {"gamerule spawn_mobs false", "time set 3000", "weather clear",
                "gamemode creative @a", "kill @e[type=!player]"}) {
                server.runCommand(rule);
            }
            context.runOnClient(client -> {
                client.gui.setScreen(null);
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            // 玩家朝 +z 站；右前是山狼，左前是原版狼，都侧着身。
            Vec3 origin = server.computeOnServer(host -> {
                ServerPlayer player = host.getPlayerList().getPlayers().getFirst();
                player.teleportTo(Math.floor(player.getX()) + 0.5, player.getY(), Math.floor(player.getZ()) + 0.5);
                player.forceSetRotation(0, false, 14, false);
                stand(player, WildBeastEntities.mountainWolf(), new Vec3(-1.6, 0, 1.6), 90);
                stand(player, EntityTypes.WOLF, new Vec3(1.9, 0, 1.6), -90);
                return player.position();
            });
            shoot(context, "wolf_01_side");
            server.computeOnServer(host -> {
                clear(host.overworld().getServer().getPlayerList().getPlayers().getFirst());
                ServerPlayer player = host.getPlayerList().getPlayers().getFirst();
                stand(player, WildBeastEntities.mountainWolf(), new Vec3(-1.5, 0, 2.4), 160);
                stand(player, EntityTypes.WOLF, new Vec3(1.5, 0, 2.4), -160);
                return true;
            });
            shoot(context, "wolf_02_front");
            hitboxes(context);
            shoot(context, "wolf_03_boxes");
            hitboxes(context);
            stride(context, world, origin, 0.8, "wolf_04_walk");
            stride(context, world, origin, 1.6, "wolf_05_run");
            hitboxes(context);
            for (BeastAct act : BeastAct.values()) {
                if (act.knownTo(BeastSpecies.MOUNTAIN_WOLF)) {
                    acting(context, world, act);
                }
            }
            hitboxes(context);
        }
    }

    /** 让山狼真的从画面一头走到另一头，隔几刻拍一张。 */
    private static void stride(ClientGameTestContext context, TestSingleplayerContext world, Vec3 origin, double speed,
                               String name) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = host.getPlayerList().getPlayers().getFirst();
            clear(player);
            MountainWolf wolf = (MountainWolf) stand(player, WildBeastEntities.mountainWolf(), new Vec3(6, 0, 3), 90);
            wolf.setNoAi(false);
            return true;
        });
        // 刚放下的狼还没落地，寻路不收；等它站稳再下令。
        context.waitTicks(10);
        double start = world.getServer().computeOnServer(host -> {
            MountainWolf wolf = wolf(host.getPlayerList().getPlayers().getFirst());
            // 它自己的主意（闲逛、跟群）会顶掉这条路。
            wolf.removeAllGoals(own -> true);
            wolf.getNavigation().moveTo(origin.x - 12, origin.y, origin.z + 3, speed);
            return wolf.getX();
        });
        for (int i = 0; i < APPROACH_LIMIT && x(world) > origin.x + 2.5; i++) {
            context.waitTick();
        }
        if (x(world) > start - 1) {
            throw new AssertionError("山狼没走起来：" + start + " → " + x(world));
        }
        for (int i = 0; i < STRIDE_SHOTS; i++) {
            still(context, name + "_" + i);
            context.waitTicks(2);
        }
    }

    /** 开着部位箱拍一遍动作：箱子要贴着身子走。 */
    private static void acting(ClientGameTestContext context, TestSingleplayerContext world, BeastAct act) {
        world.getServer().computeOnServer(host -> {
            ServerPlayer player = host.getPlayerList().getPlayers().getFirst();
            clear(player);
            stand(player, WildBeastEntities.mountainWolf(), new Vec3(-1.3, 0, 1.2), 90);
            return true;
        });
        context.waitTicks(SETTLE);
        world.getServer().computeOnServer(host -> {
            MountainWolf wolf = wolf(host.getPlayerList().getPlayers().getFirst());
            if (act == BeastAct.DEATH) {
                wolf.kill(host.overworld());
            } else {
                wolf.act(act);
            }
            return true;
        });
        int step = Math.max(2, (int) (act.seconds(BeastSpecies.MOUNTAIN_WOLF) * 20 / ACT_SHOTS));
        for (int i = 0; i < ACT_SHOTS; i++) {
            context.waitTicks(step);
            still(context, "wolf_06_" + act.name().toLowerCase(java.util.Locale.ROOT) + "_" + i);
        }
    }

    private static MountainWolf wolf(ServerPlayer player) {
        return player.level().getEntitiesOfClass(MountainWolf.class, player.getBoundingBox().inflate(40)).getFirst();
    }

    private static double x(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(host -> wolf(host.getPlayerList().getPlayers().getFirst()).getX());
    }

    private static Mob stand(ServerPlayer player, EntityType<? extends Mob> type, Vec3 offset, float yaw) {
        Mob mob = type.create(player.level(), EntitySpawnReason.COMMAND);
        Vec3 at = player.position().add(offset);
        mob.snapTo(at.x, at.y, at.z, yaw, 0);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.setNoAi(true);
        player.level().addFreshEntity(mob);
        return mob;
    }

    private static void clear(ServerPlayer player) {
        player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(40)).forEach(Mob::discard);
    }

    private static void hitboxes(ClientGameTestContext context) {
        // 和按 F3+B 是同一个开关。
        context.runOnClient(client -> client.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES));
    }

    private static void shoot(ClientGameTestContext context, String name) {
        context.waitTicks(SETTLE);
        still(context, name);
    }

    /** 测试框架自带的截图不画部位箱，用拍片那一套。 */
    private static void still(ClientGameTestContext context, String name) {
        var file = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve(name + ".png");
        context.runOnClient(client -> {
            file.getParent().toFile().mkdirs();
            BeastFilm.capture(client, file);
        });
    }
}
