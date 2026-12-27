package dev.kizuna.meridian.wildbeasts.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.kizuna.meridian.wildbeasts.fabric.WildBeast;
import dev.kizuna.meridian.wildbeasts.server.BeastRank;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** 走兽的渲染器：按档换贴图和后备模型，整只按物种的倍数放大。身子由 PA 画，它没接手时才用后备模型。 */
final class BeastRenderer extends MobRenderer<WildBeast, BeastRenderer.State, BeastModel> {
    private static final float SHADOW_PER_WIDTH = 0.6F;

    static final class State extends LivingEntityRenderState {
        BeastRank rank = BeastRank.UNOPENED;
        List<String> tack = List.of();
    }

    private final BeastSpecies species;
    private final Map<BeastRank, BeastModel> models = new EnumMap<>(BeastRank.class);

    BeastRenderer(EntityRendererProvider.Context context, BeastSpecies species) {
        super(context, new BeastModel(species.model(BeastRank.UNOPENED)),
                (float) species.shape().width() * SHADOW_PER_WIDTH);
        this.species = species;
        for (var rank : BeastRank.values()) {
            models.put(rank, rank == BeastRank.UNOPENED ? model : new BeastModel(species.model(rank)));
        }
        addLayer(new TackLayer(this, species));
    }

    static String geometry(String model) {
        return "/assets/" + WildBeastContent.NAMESPACE + "/geo/" + model + ".geo.json";
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(WildBeast beast, State state, float partialTick) {
        // PA 在父类取状态时就要按这只的模型取帧，先换好。
        state.rank = beast.rank();
        state.tack = beast.tack().stream().map(kind -> TackCatalog.piece(kind, species.model(beast.rank()))).toList();
        model = models.get(state.rank);
        super.extractRenderState(beast, state, partialTick);
        // 倒下后只在挨那一下时发红，不整段都红。
        state.hasRedOverlay = beast.hurtTime > 0;
    }

    @Override
    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        model = models.get(state.rank);
        super.submit(state, poses, collector, camera);
    }

    @Override
    protected void scale(State state, PoseStack poses) {
        float scale = (float) species.shape().scale();
        poses.scale(scale, scale, scale);
    }

    /** 倒地用自己的剪辑，不要原版的整体翻倒。 */
    @Override
    protected float getFlipDegrees() {
        return 0;
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return Identifier.fromNamespaceAndPath(WildBeastContent.NAMESPACE,
                "textures/entity/" + species.model(state.rank) + ".png");
    }
}
