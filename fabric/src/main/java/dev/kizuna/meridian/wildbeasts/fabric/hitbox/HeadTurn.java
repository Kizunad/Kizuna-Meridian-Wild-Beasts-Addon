package dev.kizuna.meridian.wildbeasts.fabric.hitbox;

import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartPose;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Turn;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** 没在出招时的姿势：站定，头颈绕颈根跟着视线转。 */
public final class HeadTurn {
    private static final float MAX_YAW = 60;
    private static final float MAX_PITCH = 45;

    private HeadTurn() { }

    /** 迈着步：身子和腿照步态走，头颈在步态放低、前送的地方再跟着视线转。 */
    public static PartPose of(LivingEntity beast, Vec neckRoot, PartPose stride) {
        var turned = of(beast, neckRoot);
        return new PartPose() {
            @Override
            public Turn of(String box) {
                var step = stride.of(box);
                var look = turned.of(box);
                return look == Turn.NONE ? step
                        : new Turn(look.pivot(), look.pitch(), look.yaw(), look.roll(), step.move());
            }

            @Override
            public List<Turn> sweep(String box) {
                return PartBox.leg(box) ? stride.sweep(box) : List.of(of(box));
            }
        };
    }

    public static PartPose of(LivingEntity beast, Vec neckRoot) {
        float yaw = Mth.clamp(Mth.wrapDegrees(beast.getYHeadRot() - beast.yBodyRot), -MAX_YAW, MAX_YAW);
        float pitch = Mth.clamp(beast.getXRot(), -MAX_PITCH, MAX_PITCH);
        var head = new Turn(neckRoot, Math.toRadians(pitch), -Math.toRadians(yaw), 0, Vec.ZERO);
        return box -> {
            String part = PartBox.partOf(box);
            return part.equals("head") || part.equals("neck") ? head : Turn.NONE;
        };
    }
}
