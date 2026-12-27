package dev.kizuna.meridian.wildbeasts.fabric.client;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.List;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/** 走兽的后备模型：PA 没接管的那几帧用它，只有转头和对角迈腿。 */
final class BeastModel extends EntityModel<LivingEntityRenderState> {
    private static final float NECK_SHARE = 0.4F;
    private static final float STRIDE = 0.9F;
    private static final float CADENCE = 0.6662F;

    private final ModelPart neck;
    private final ModelPart head;
    /** 对角的两对腿，一对往前时另一对往后；鸟和蛇没有。 */
    private final List<ModelPart> leading;
    private final List<ModelPart> trailing;

    BeastModel(String name) {
        super(load(name));
        ModelPart root = root();
        if (root.getChild("root").hasChild("body")) {
            neck = root.getChild("root").getChild("body").getChild("neck");
            head = neck.getChild("neck_b").getChild("neck_c").getChild("head");
            leading = List.of();
            trailing = List.of();
            return;
        }
        if (root.getChild("root").hasChild("s07")) {
            neck = root.getChild("root").getChild("s07").getChild("s06").getChild("s05").getChild("s04");
            head = neck.getChild("s03").getChild("s02").getChild("s01").getChild("head");
            leading = List.of();
            trailing = List.of();
            return;
        }
        ModelPart hips = root.getChild("root").getChild("hips");
        ModelPart chest = hips.getChild("chest");
        neck = chest.getChild("neck");
        // 大骨表的头挂在颈上半节，山狼的直接挂在颈上。
        head = (neck.hasChild("neck_b") ? neck.getChild("neck_b") : neck).getChild("head");
        leading = List.of(chest.getChild("l_fore_upper"), hips.getChild("r_hind_upper"));
        trailing = List.of(chest.getChild("r_fore_upper"), hips.getChild("l_hind_upper"));
    }

    /** 山狼是盒式贴图，走原版烘焙；数据包里的都是逐面贴图。 */
    private static ModelPart load(String name) {
        String path = BeastRenderer.geometry(name);
        return name.equals(BeastSpecies.MOUNTAIN_WOLF.id()) ? BeastGeometry.layer(path).bakeRoot()
                : BeastGeometry.bake(path);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
        neck.yRot += state.yRot * Mth.DEG_TO_RAD * NECK_SHARE;
        neck.xRot += state.xRot * Mth.DEG_TO_RAD * NECK_SHARE;
        head.yRot += state.yRot * Mth.DEG_TO_RAD * (1 - NECK_SHARE);
        head.xRot += state.xRot * Mth.DEG_TO_RAD * (1 - NECK_SHARE);
        float swing = Mth.cos(state.walkAnimationPos * CADENCE) * STRIDE * state.walkAnimationSpeed;
        leading.forEach(leg -> leg.xRot += swing);
        trailing.forEach(leg -> leg.xRot -= swing);
    }
}
