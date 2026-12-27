package dev.kizuna.meridian.wildbeasts.fabric.client;

import com.google.gson.JsonParser;
import com.google.protobuf.ByteString;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.EntityAnimationRequest;
import dev.kizuna.playeranimation.protocol.pb.EntityAnimationProtocol.RegisterLayer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;

/** 马具目录：每件配哪几份兽身、用哪份几何和贴图，并把几何登记给 PA。只在客户端渲染线程用。 */
final class TackCatalog {
    private static final String CATALOG = "/assets/" + WildBeastContent.NAMESPACE + "/tack/tack.json";

    /** bodies 是兽身的模型名（和 {@code BeastSpecies.model} 同一套），这几份的枢轴都和这件一致。 */
    record Piece(String id, List<String> bodies) {
        /** 几何和贴图都放在 tack/ 下，后备模型也按这个名字读。 */
        String model() {
            return "tack/" + id;
        }

        Identifier texture() {
            return Identifier.fromNamespaceAndPath(WildBeastContent.NAMESPACE, "textures/entity/" + model() + ".png");
        }
    }

    /** PA 收下了的那些。没收下的不画：兽身跟着骨走、马具停在后备姿势上，会画错位置。 */
    private static final Set<String> READY = new HashSet<>();

    private TackCatalog() { }

    /** 一套鞍具在这份兽身上是哪一件。 */
    static String piece(String kind, String model) {
        return kind + "_" + model;
    }

    static Map<String, Piece> load() {
        var json = JsonParser.parseString(new String(BeastGeometry.read(CATALOG), StandardCharsets.UTF_8))
                .getAsJsonObject();
        Map<String, Piece> pieces = new LinkedHashMap<>();
        json.entrySet().forEach(entry -> pieces.put(entry.getKey(), new Piece(entry.getKey(),
                entry.getValue().getAsJsonObject().getAsJsonArray("bodies").asList().stream()
                        .map(body -> body.getAsString()).toList())));
        return pieces;
    }

    /** 兽身都登记完以后再调；send 说这条 PA 收没收。 */
    static void register(Predicate<EntityAnimationRequest> send) {
        READY.clear();
        for (var piece : load().values()) {
            var layer = RegisterLayer.newBuilder().setTexture(piece.texture().toString())
                    .setGeometryId("geometry.tack." + piece.id())
                    .setGeometryJson(ByteString.copyFrom(BeastGeometry.read(BeastRenderer.geometry(piece.model()))));
            piece.bodies().forEach(body -> layer.addBodyGeometryId(BeastAnimations.geometryId(body)));
            if (send.test(EntityAnimationRequest.newBuilder().setRequestId("tack:" + piece.id())
                    .setRegisterLayer(layer).build())) {
                READY.add(piece.id());
            }
        }
    }

    static boolean ready(Piece piece) {
        return READY.contains(piece.id());
    }
}
