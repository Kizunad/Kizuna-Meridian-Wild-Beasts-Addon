package dev.kizuna.meridian.wildbeasts.clienttest.mixin;

import dev.kizuna.meridian.wildbeasts.clienttest.SteedFilm;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 实拍时把机位挪到马的旁边；镜头实体还是本地玩家，所以骑手自己也画得出来。 */
@Mixin(Camera.class)
public abstract class FilmCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);

    @Shadow protected abstract void setPosition(Vec3 position);

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void stand(float partialTick, CallbackInfo info) {
        var view = SteedFilm.view();
        if (view != null) {
            setRotation(view.yaw(), view.pitch());
            setPosition(view.eye());
        }
    }
}
