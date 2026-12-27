package dev.kizuna.meridian.wildbeasts.fabric.hitbox;

import dev.kizuna.meridian.technique.fabric.world.PartHitTarget;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedAnatomy;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes.Placed;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartPose;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.Optional;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * 有分部位碰撞箱的野兽。实现它就有三样：准星和弹丸只认部位箱（原来那个大箱只管走路碰撞）、打中哪个箱伤哪个部位、
 * F3+B 画得出各个箱。箱子跟 {@link #partPose()} 走。
 *
 * <p>两端各自按同步过的位置、朝向和动作算；伤哪个部位只由服务端算，不听客户端报。</p>
 */
public interface PartedBeast extends PartHitTarget {
    /** 攻击线从眼睛往前量多远；够长就行，够不够得着已经由出手那边判过。 */
    double STRIKE_REACH = 8;

    PartHitboxes partHitboxes();

    PartPose partPose();

    private LivingEntity self() {
        return (LivingEntity) this;
    }

    default Placed placed() {
        return placed(self().position(), self().yBodyRot);
    }

    default Placed placed(Vec3 feet, float bodyYaw) {
        // 原版的朝向角向右为正，这里向左为正。
        return new Placed(vec(feet), -Math.toRadians(bodyYaw), self().getScale());
    }

    /** 这条线打不打得中身上任何一个箱；返回落点。 */
    default Optional<Vec3> clipParts(Vec3 from, Vec3 to, double margin) {
        return partHitboxes().clip(placed(), partPose(), vec(from), vec(to), margin)
                .map(hit -> from.lerp(to, hit.along()));
    }

    /** 这一下打中哪个部位；不是冲着身上某处来的伤返回空。 */
    default Optional<String> hitPart(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile projectile) {
            // 原版先把弹丸挪到落点再结算，所以从上一刻的位置往前量。
            Vec3 step = projectile.getDeltaMovement();
            return Optional.of(along(projectile.position().subtract(step), projectile.position().add(step),
                    projectile.getBbWidth() / 2));
        }
        if (direct instanceof LivingEntity attacker) {
            Vec3 eye = attacker.getEyePosition();
            return Optional.of(along(eye, eye.add(attacker.getLookAngle().scale(STRIKE_REACH)), 0));
        }
        Vec3 origin = source.getSourcePosition();
        // 爆炸、落石这类有来处的，伤离来处最近的部位。
        return origin == null ? Optional.empty()
                : Optional.of(partHitboxes().nearest(placed(), partPose(), vec(origin), vec(origin)));
    }

    private String along(Vec3 from, Vec3 to, double margin) {
        // 先按弹丸正中那条线量：粗细只管擦边算不算打中，不能让旁边更宽的部位抢走正对着的那个。
        return partHitboxes().clip(placed(), partPose(), vec(from), vec(to), 0)
                .or(() -> partHitboxes().clip(placed(), partPose(), vec(from), vec(to), margin))
                .map(PartHitboxes.Hit::part)
                .orElseGet(() -> partHitboxes().nearest(placed(), partPose(), vec(from), vec(to)));
    }

    @Override
    default Optional<String> hitGroup(DamageSource source) {
        return hitPart(source).map(QuadrupedAnatomy::hitGroup);
    }

    private static Vec vec(Vec3 point) {
        return new Vec(point.x, point.y, point.z);
    }
}
