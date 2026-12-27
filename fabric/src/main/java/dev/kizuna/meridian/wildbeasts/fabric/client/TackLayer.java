package dev.kizuna.meridian.wildbeasts.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 穿在兽身上的马具，每件各画一层。形状由 PA 按贴图换成那件的几何，跟着兽身的骨走；PA 没接手的那几帧画后备模型。 */
final class TackLayer extends RenderLayer<BeastRenderer.State, BeastModel> {
    private static final Logger LOG = LoggerFactory.getLogger("meridian_wild_beasts");
    private static final int WHITE = -1;

    private record Worn(TackCatalog.Piece piece, BeastModel model) { }

    private final BeastSpecies species;
    /** 这种兽穿得上的那些。 */
    private final Map<String, Worn> pieces = new HashMap<>();

    TackLayer(RenderLayerParent<BeastRenderer.State, BeastModel> renderer, BeastSpecies species) {
        super(renderer);
        this.species = species;
        try {
            for (var piece : TackCatalog.load().values()) {
                if (species.models().stream().anyMatch(piece.bodies()::contains)) {
                    pieces.put(piece.id(), new Worn(piece, new BeastModel(piece.model())));
                }
            }
        } catch (RuntimeException exception) {
            // 马具读坏了只是不画马具，不能连兽带游戏一起倒。
            pieces.clear();
            LOG.error("{} 的马具读不出来，不画", species.id(), exception);
        }
    }

    @Override
    public void submit(PoseStack poses, SubmitNodeCollector collector, int light, BeastRenderer.State state,
                       float yRot, float xRot) {
        String body = species.model(state.rank);
        int order = 1;
        for (String id : state.tack) {
            Worn worn = pieces.get(id);
            if (worn == null || !TackCatalog.ready(worn.piece()) || !worn.piece().bodies().contains(body)) {
                continue;
            }
            // 隐身时原版这个方法自己不画；叠穿的按列表先后排，后穿的画在外面。
            coloredCutoutModelCopyLayerRender(worn.model(), worn.piece().texture(), poses, collector, light, state,
                    WHITE, order++);
        }
    }
}
