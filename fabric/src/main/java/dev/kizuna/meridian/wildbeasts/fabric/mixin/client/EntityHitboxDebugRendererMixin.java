package dev.kizuna.meridian.wildbeasts.fabric.mixin.client;

import dev.kizuna.meridian.wildbeasts.fabric.hitbox.PartedBeast;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import net.minecraft.client.renderer.debug.EntityHitboxDebugRenderer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** F3+B 时给有部位箱的野兽画出每个箱，跟着动作转。 */
@Mixin(EntityHitboxDebugRenderer.class)
abstract class EntityHitboxDebugRendererMixin {
    private static final int COLOR = 0xFF40C0FF;
    private static final int SWEEP_STRIDE = 4;
    /** 只差一位的两个角之间有一条棱。 */
    private static final int[] AXES = {1, 2, 4};

    @Inject(method = "showHitboxes", at = @At("TAIL"))
    private void meridian$showPartBoxes(Entity entity, float partialTick, boolean server, CallbackInfo callback) {
        if (!(entity instanceof PartedBeast beast) || !(entity instanceof LivingEntity living)) {
            return;
        }
        var body = beast.placed(living.getPosition(partialTick),
                Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot));
        var pose = beast.partPose();
        for (var box : beast.partHitboxes().boxes()) {
            var sweep = pose.sweep(box.id());
            // 迈着步的腿有一圈，隔几处画一个，不然糊成一片。
            for (int place = 0; place < sweep.size(); place += SWEEP_STRIDE) {
                outline(PartHitboxes.corners(box, body, sweep.get(place)));
            }
        }
    }

    private static void outline(Vec[] corners) {
        for (int i = 0; i < corners.length; i++) {
            for (int axis : AXES) {
                if ((i & axis) == 0) {
                    Gizmos.line(point(corners[i]), point(corners[i | axis]), COLOR);
                }
            }
        }
    }

    private static Vec3 point(Vec corner) {
        return new Vec3(corner.x(), corner.y(), corner.z());
    }
}
