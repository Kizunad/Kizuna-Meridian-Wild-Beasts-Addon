package dev.kizuna.meridian.wildbeasts.clienttest;

import dev.kizuna.backpack3d.api.NpcEquipment;
import dev.kizuna.bs3dgear.api.GearDress;
import dev.kizuna.bs3dgear.server.DressDummy;
import dev.kizuna.meridian.decor.prop.Props;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** 实拍：野兽材料做的行头穿在假人身上绕一圈、再跑一段，三件摆设摆出来绕一圈，坐一回熊皮褥。只在 -PbeastFilm=goods 时跑。 */
public final class GoodsFilm implements FabricClientGameTest {
    /** 一段：名字、穿戴物、另外背的容器或挂件、跑不跑。 */
    private record Scene(String name, List<String> wear, List<String> carry, boolean run) { }

    private static final String CUIRASS = "meridian_wild_beasts:dark_scale_cuirass";
    private static final String PLUME = "meridian_wild_beasts:egret_hat_plume";
    private static final List<String> CHARMS = List.of("meridian_wild_beasts:leader_fang_pendant",
            "meridian_wild_beasts:golden_claw_pendant", "meridian_wild_beasts:eagle_talon_pendant",
            "meridian_wild_beasts:golden_plume_fan");
    private static final List<Scene> SCENES = List.of(
            new Scene("cuirass", List.of("bs3d_gear:jin_zhuang_ku", "bs3d_gear:pi_xue", CUIRASS), List.of(), true),
            new Scene("cuirass_box", List.of("bs3d_gear:jin_zhuang_ku", CUIRASS), List.of("bs3d:mu_bei_xiang"), false),
            new Scene("cuirass_basket", List.of("bs3d_gear:jin_zhuang_ku", CUIRASS), List.of("bs3d:zhu_bei_lou"), false),
            new Scene("cuirass_sword_case", List.of("bs3d_gear:jin_zhuang_ku", CUIRASS),
                    List.of("bs3d_quickbar:sword_case"), false),
            new Scene("charms_plain", with(CHARMS, "bs3d_gear:jin_zhuang_shang", "bs3d_gear:jin_zhuang_ku"), List.of(), true),
            new Scene("charms_robe", with(CHARMS, "bs3d_gear:chang_shan", "bs3d_gear:fang_jin", PLUME), List.of(), true),
            new Scene("all_with_cuirass", with(CHARMS, "bs3d_gear:jin_zhuang_ku", CUIRASS, "bs3d_gear:lie_hu_mao", PLUME),
                    List.of(), true));
    private static final List<String> HATS = List.of("bs3d_gear:mo_e", "bs3d_gear:fang_jin", "bs3d_gear:gua_pi_mao",
            "bs3d_gear:lie_hu_mao", "bs3d_gear:hun_yuan_jin", "bs3d_gear:dou_li");
    private static final List<String> PROPS = List.of("white_brow_rug", "white_brow_skull_stand", "bear_pelt_bedding");
    private static final int SETTLE = 40;
    private static final int ORBIT = 48;
    private static final int RUN = 40;
    private static final int TURN = 8;
    private static final double RUN_STEP = 0.28;
    private static final double EYE = 1.62;
    private static final float RUN_YAW = -90;
    /** 不对的地方先记着，拍完再一起报。 */
    private static final List<String> WRONG = new CopyOnWriteArrayList<>();

    /** 机位：眼睛在哪、看向哪。 */
    private record Shot(Vec3 eye, Vec3 at) { }

    static boolean only() {
        return System.getProperty("meridian.wild_beasts.film", "").equals("goods");
    }

    private static List<String> with(List<String> charms, String... more) {
        return Stream.concat(Stream.of(more), charms.stream()).toList();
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
            icons(context, world);
            context.runOnClient(client -> {
                client.options.pauseOnLostFocus = false;
                client.options.fov().set(50);
                client.options.setCameraType(CameraType.FIRST_PERSON);
                if (!client.gui.hud.isHidden()) {
                    client.gui.hud.toggle();
                }
            });
            world.getServer().runCommand("gamemode spectator @a");
            Vec3 stage = world.getServer().computeOnServer(host -> Vec3.atBottomCenterOf(player(host).blockPosition()));
            for (var scene : SCENES) {
                dressed(context, world, stage, scene);
            }
            hats(context, world, stage);
            props(context, world, stage);
        }
        if (!WRONG.isEmpty()) {
            throw new AssertionError(String.join("；", WRONG));
        }
    }

    /** 九件的图标和名字。 */
    private static void icons(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runOnServer(host -> {
            var ids = new ArrayList<>(CHARMS);
            ids.addAll(List.of(CUIRASS, PLUME));
            PROPS.forEach(name -> ids.add("meridian_decor:" + name));
            for (int slot = 0; slot < ids.size(); slot++) {
                player(host).getInventory().setItem(slot, stack(ids.get(slot)));
            }
        });
        world.getServer().runCommand("gamemode survival @a");
        context.waitTicks(SETTLE);
        context.runOnClient(client -> client.gui.setScreen(new InventoryScreen(client.player)));
        context.waitTicks(SETTLE);
        context.takeScreenshot("goods_icons");
        context.runOnClient(client -> client.gui.setScreen(null));
        world.getServer().runCommand("clear @a");
    }

    private static void dressed(ClientGameTestContext context, TestSingleplayerContext world, Vec3 stage, Scene scene) {
        int id = world.getServer().computeOnServer(host -> {
            clear(player(host));
            return dummy(host, stage, 0, scene.wear(), scene.carry()).getId();
        });
        context.runOnClient(client -> look(client, orbit(stage, 0, 3.2, 1.15, 1.0)));
        context.waitTicks(SETTLE);
        int pieces = scene.wear().size() + scene.carry().size();
        context.runOnClient(client -> {
            var shown = NpcEquipment.appearance((LivingEntity) client.level.getEntity(id));
            long seen = shown == null ? 0 : shown.models().stream().map(model -> model.getItemType()).distinct().count();
            if (seen != pieces) {
                WRONG.add(scene.name() + " 该看见 " + pieces + " 件，实有 " + seen);
            }
        });
        film(context, scene.name() + "/orbit", ORBIT, i -> orbit(stage, 360.0 * i / ORBIT, 3.2, 1.15, 1.0), client -> { });
        if (!scene.run()) {
            return;
        }
        // 跑只在客户端挪，一刻一步，帧和步子对得上；先退到起点转好身，这几刻不拍。
        for (int i = 0; i < TURN; i++) {
            context.runOnClient(client -> stride(client, id, stage, 0));
            context.waitTick();
        }
        int[] step = {0};
        film(context, scene.name() + "/run_side", RUN, i -> null, client -> {
            Vec3 at = stride(client, id, stage, step[0]++);
            look(client, new Shot(at.add(0, 1.1, 3.4), at.add(0, 0.95, 0)));
        });
        for (int i = 0; i < TURN; i++) {
            context.runOnClient(client -> stride(client, id, stage, 0));
            context.waitTick();
        }
        step[0] = 0;
        film(context, scene.name() + "/run_front", RUN, i -> null, client -> {
            Vec3 at = stride(client, id, stage, step[0]++);
            look(client, new Shot(at.add(2.8, 1.2, 1.8), at.add(0, 0.95, 0)));
        });
    }

    private static Vec3 stride(Minecraft client, int id, Vec3 stage, int step) {
        var shown = (LivingEntity) client.level.getEntity(id);
        shown.moveOrInterpolateTo(stage.add((step - RUN / 2.0) * RUN_STEP, 0, 0), RUN_YAW, 0);
        shown.setYHeadRot(RUN_YAW);
        return shown.position();
    }

    /** 帽翎配六样帽子站一排，看右侧。 */
    private static void hats(ClientGameTestContext context, TestSingleplayerContext world, Vec3 stage) {
        world.getServer().runOnServer(host -> {
            clear(player(host));
            for (int i = 0; i < HATS.size(); i++) {
                dummy(host, stage.add((i - (HATS.size() - 1) / 2.0) * 1.3, 0, 0), 0,
                        List.of("bs3d_gear:jin_zhuang_shang", HATS.get(i), PLUME), List.of());
            }
        });
        context.runOnClient(client -> look(client, new Shot(stage.add(0, 1.9, 5), stage.add(0, 1.5, 0))));
        context.waitTicks(SETTLE);
        // 假人面朝 +Z，右手在 -X。
        for (var view : List.of(new Vec3(0, 1.9, 5.4), new Vec3(-4.6, 2.2, 3.2), new Vec3(-4.2, 2.4, -3.4))) {
            context.runOnClient(client -> look(client, new Shot(stage.add(view), stage.add(0, 1.55, 0))));
            context.waitTicks(3);
            still(context, "hats_" + (view.x == 0 ? "front" : view.z > 0 ? "right" : "back"));
        }
    }

    private static void props(ClientGameTestContext context, TestSingleplayerContext world, Vec3 stage) {
        for (String name : PROPS) {
            var cell = BlockPos.containing(stage);
            world.getServer().runOnServer(host -> {
                var player = player(host);
                clear(player);
                var level = player.level();
                for (var floor : BlockPos.betweenClosed(cell.offset(-6, -1, -6), cell.offset(6, -1, 6))) {
                    level.setBlockAndUpdate(floor, Blocks.SPRUCE_PLANKS.defaultBlockState());
                    level.setBlockAndUpdate(floor.above(), Blocks.AIR.defaultBlockState());
                }
                if (!Props.place(level, cell, Identifier.fromNamespaceAndPath("meridian_decor", name), Direction.SOUTH)) {
                    WRONG.add(name + " 没摆下去");
                }
                // 旁边站个人比大小，站在绕拍的圈外，不挡镜头。
                dummy(host, stage.add(-4.4, 0, 0), -60, List.of(), List.of());
            });
            boolean small = name.equals("white_brow_skull_stand");
            Vec3 middle = small ? stage : stage.add(0, 0, -0.5);
            context.runOnClient(client -> look(client, orbit(middle, 0, 3, 1.8, 0.2)));
            context.waitTicks(SETTLE);
            film(context, name + "/orbit", ORBIT, i -> orbit(middle, 360.0 * i / ORBIT, small ? 1.7 : 3, small ? 1.1 : 2, 0.3),
                    client -> { });
            if (name.equals("bear_pelt_bedding")) {
                sit(context, world, stage, cell);
            }
        }
    }

    /** 走真的右键：玩家坐到褥子上，从旁边看。 */
    private static void sit(ClientGameTestContext context, TestSingleplayerContext world, Vec3 stage, BlockPos cell) {
        world.getServer().runCommand("gamemode creative @a");
        world.getServer().runOnServer(host -> {
            var player = player(host);
            clear(player);
            player.teleportTo(player.level(), stage.x, stage.y, stage.z + 1.5, Set.of(), 180, 0, true);
            var state = player.level().getBlockState(cell);
            state.useWithoutItem(player.level(), player, new BlockHitResult(Vec3.atCenterOf(cell), Direction.UP, cell, false));
            if (!player.isPassenger()) {
                WRONG.add("熊皮褥坐不下去");
            }
        });
        context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        for (int turn = 0; turn < 3; turn++) {
            float yaw = 40 * turn - 40;
            context.runOnClient(client -> client.player.absSnapRotationTo(client.player.getYRot() + yaw, -20));
            context.waitTicks(SETTLE);
            still(context, "bear_pelt_bedding_sit_" + turn);
        }
    }

    private static Shot orbit(Vec3 target, double degrees, double distance, double height, double lookHeight) {
        double angle = Math.toRadians(degrees);
        return new Shot(target.add(Math.sin(angle) * distance, height, Math.cos(angle) * distance), target.add(0, lookHeight, 0));
    }

    private static void look(Minecraft client, Shot shot) {
        Vec3 way = shot.at().subtract(shot.eye());
        float yaw = (float) Math.toDegrees(Math.atan2(-way.x, way.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance()));
        client.player.snapTo(shot.eye().x, shot.eye().y - EYE, shot.eye().z, yaw, pitch);
        client.player.setYHeadRot(yaw);
    }

    /** 一刻一帧。机位给 null 的由 act 自己摆。 */
    private static void film(ClientGameTestContext context, String name, int frames, IntFunction<Shot> camera,
                             Consumer<Minecraft> act) {
        var directory = FabricLoader.getInstance().getGameDir().resolve("film").resolve(name);
        try {
            Files.createDirectories(directory);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        for (int i = 0; i < frames; i++) {
            var frame = directory.resolve("%04d.png".formatted(i));
            var shot = camera.apply(i);
            context.runOnClient(client -> {
                act.accept(client);
                if (shot != null) {
                    look(client, shot);
                }
                BeastFilm.capture(client, frame);
            });
            context.waitTick();
        }
    }

    private static void still(ClientGameTestContext context, String name) {
        var file = FabricLoader.getInstance().getGameDir().resolve("screenshots").resolve(name + ".png");
        context.runOnClient(client -> {
            file.getParent().toFile().mkdirs();
            BeastFilm.capture(client, file);
        });
    }

    private static Mannequin dummy(MinecraftServer host, Vec3 at, float yaw, List<String> wear, List<String> carry) {
        var dress = new GearDress("goods", wear.stream().map(Identifier::parse).toList(), null);
        var dummy = DressDummy.spawn(player(host).level(), at, yaw, dress);
        carry.forEach(id -> NpcEquipment.wear(dummy, stack(id)));
        return dummy;
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElseThrow());
    }

    private static ServerPlayer player(MinecraftServer host) {
        return host.getPlayerList().getPlayers().getFirst();
    }

    private static void clear(ServerPlayer player) {
        player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(40),
                entity -> !(entity instanceof Player)).forEach(Entity::discard);
    }
}
