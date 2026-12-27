package dev.kizuna.meridian.wildbeasts.fabric.client;

import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import dev.kizuna.meridian.wildbeasts.fabric.BeastAct;
import dev.kizuna.meridian.wildbeasts.fabric.Bird;
import dev.kizuna.meridian.wildbeasts.fabric.Snake;
import dev.kizuna.meridian.wildbeasts.fabric.Steed;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeast;
import dev.kizuna.meridian.wildbeasts.server.BeastRank;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.playeranimation.api.PlayerAnimationHost;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.Automatic;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.BindGeometry;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationRequest;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationResponse;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.Play;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.RegisterGeometry;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.Stop;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 把野兽的几何交给 PA，并按客户端看到的步速交站、走、跑；扑、咬、受击、倒地照服务端定的动作播。出什么错都只记日志，画面退回后备模型。 */
final class BeastAnimations implements ResourceManagerReloadListener {
    private static final Logger LOG = LoggerFactory.getLogger("meridian_wild_beasts");
    private static final double TICKS_PER_SECOND = 20;
    /** 位置同步有抖动，步速取滑动平均。 */
    private static final double SMOOTHING = 0.3;
    /** 状态不变也隔一秒重交一次：PA 在资源重载时会清空播放表。 */
    private static final int REFRESH_TICKS = 20;

    private record Shown(WildBeast beast, double speed, Gait gait, String clip, float rate, int sentAt) { }

    private record Bound(WildBeast beast, String model) { }

    private record Acting(WildBeast beast, BeastAct act, long start) { }

    private final Map<Integer, Shown> shown = new HashMap<>();
    private final Map<Integer, Acting> acting = new HashMap<>();
    private final Map<Integer, Bound> bound = new HashMap<>();
    private final Set<String> complaints = new HashSet<>();
    private PlayerAnimationHost host;

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        shown.clear();
        acting.clear();
        complaints.clear();
        bound.clear();
        for (var species : BeastSpecies.values()) {
            // 实体类型先对上凡兽那份；别的档按单只再绑。
            species.models().stream().distinct().forEach(model -> {
                var geometry = RegisterGeometry.newBuilder().setGeometryId(geometryId(model))
                        .setGeometryJson(ByteString.copyFrom(BeastGeometry.read(BeastRenderer.geometry(model))))
                        .setRig(species == BeastSpecies.MOUNTAIN_WOLF ? "quadruped" : species.build().rig());
                if (model.equals(species.model(BeastRank.UNOPENED))) {
                    geometry.addEntityTypes(species.qualifiedId());
                }
                send(EntityAnimationRequest.newBuilder().setRequestId("register:" + model)
                        .setRegisterGeometry(geometry).build());
            });
        }
        // 马具要对着兽身核枢轴，排在兽身后面。
        TackCatalog.register(this::send);
    }

    static String geometryId(String model) {
        return "geometry.beast." + model;
    }

    void tick(Minecraft client) {
        var level = client.level;
        if (level == null) {
            shown.clear();
            acting.clear();
            bound.clear();
            return;
        }
        if (client.isPaused()) {
            return;
        }
        shown.values().removeIf(entry -> entry.beast().isRemoved() || entry.beast().level() != level);
        bound.values().removeIf(entry -> entry.beast().isRemoved() || entry.beast().level() != level);
        acting.values().removeIf(entry -> entry.beast().isRemoved() || entry.beast().level() != level);
        for (var entity : level.entitiesForRendering()) {
            if (entity instanceof WildBeast beast) {
                bind(beast);
                update(beast);
                act(beast);
            }
        }
    }

    /** 通炁、异兽有自己的模型：按单只绑过去。 */
    private void bind(WildBeast beast) {
        String model = beast.species().model(beast.rank());
        Bound last = bound.get(beast.getId());
        String current = last != null && last.beast() == beast ? last.model()
                : beast.species().model(BeastRank.UNOPENED);
        if (!model.equals(current)) {
            send(EntityAnimationRequest.newBuilder().setBindGeometry(BindGeometry.newBuilder()
                    .setEntityId(beast.getId()).setGeometryId(geometryId(model))).build());
        }
        bound.put(beast.getId(), new Bound(beast, model));
    }

    private void update(WildBeast beast) {
        int id = beast.getId();
        Shown last = shown.get(id);
        // 个头大的步子也大，除掉个头再挑步态和播放速度，掌才踩得住地。
        double now = Math.hypot(beast.getX() - beast.xo, beast.getZ() - beast.zo) * TICKS_PER_SECOND
                / beast.getScale();
        double speed = last == null ? now : last.speed() + (now - last.speed()) * SMOOTHING;
        Gait before = last == null ? Gait.STAND : last.gait();
        Gait gait = beast instanceof Steed steed && steed.isVehicle() ? Gait.ridden(steed.pace(), speed)
                : Gait.of(beast.species(), speed, before, beast.stalking());
        var loop = beast.loopClip();
        String clip = loop.orElseGet(() -> gait.clip(beast.species()));
        float rate = loop.isPresent() ? 1 : gait.rate(beast.species(), speed);
        if (last != null && last.beast() == beast && last.clip().equals(clip) && last.rate() == rate
                && beast.tickCount - last.sentAt() < REFRESH_TICKS) {
            shown.put(id, new Shown(beast, speed, gait, clip, rate, last.sentAt()));
            return;
        }
        send(EntityAnimationRequest.newBuilder().setAutomatic(Automatic.newBuilder().setEntityId(id)
                .setBaseAnimationId(clip).setBaseRate(rate)).build());
        shown.put(id, new Shown(beast, speed, gait, clip, rate, beast.tickCount));
    }

    /** 换了动作就停掉上一段、从服务端定的那一刻起播新的；半路才看见的狼也接得上。 */
    private void act(WildBeast beast) {
        int id = beast.getId();
        BeastAct act = beast.act();
        Acting last = acting.get(id);
        if (last != null && last.beast() == beast && last.act() == act && last.start() == beast.actStart()) {
            return;
        }
        if (last != null && last.act() != BeastAct.NONE) {
            send(EntityAnimationRequest.newBuilder().setStop(Stop.newBuilder().setEntityId(id)
                    .setAnimationId(last.act().clip(beast.species()))).build());
        }
        if (act != BeastAct.NONE) {
            send(EntityAnimationRequest.newBuilder().setPlay(Play.newBuilder().setEntityId(id)
                    .setAnimationId(act.clip(beast.species())).setStartTick(beast.actStart())).build());
        }
        acting.put(id, new Acting(beast, act, beast.actStart()));
    }

    /** PA 收下了才是 true。 */
    private boolean send(EntityAnimationRequest request) {
        String problem;
        try {
            var response = EntityAnimationResponse.parseFrom(host().exchange(request.toByteArray()));
            if (response.getCode() == EntityAnimationResponse.Code.OK) {
                return true;
            }
            problem = response.getCode() + " " + response.getDetail();
        } catch (InvalidProtocolBufferException | RuntimeException exception) {
            problem = exception.toString();
        }
        if (complaints.add(request.getOperationCase() + problem)) {
            LOG.error("PA 没收野兽动画请求 {}：{}", request.getOperationCase(), problem);
        }
        return false;
    }

    private PlayerAnimationHost host() {
        if (host == null) {
            host = FabricLoader.getInstance().getEntrypoints(PlayerAnimationHost.ENTRYPOINT, PlayerAnimationHost.class)
                    .getFirst();
        }
        return host;
    }
}
