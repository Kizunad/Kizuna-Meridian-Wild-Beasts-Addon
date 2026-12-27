package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.SerpentBuild;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartPose;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 蛇：平时歇着、慢慢游走，抓兔子和鸡。人走近了先盘起来咝叫，再近才弹出去咬；僵持久了自己溜走。
 * 只有盘好了才弹得出去。毒囊咬一口空一截，慢慢再攒。
 * 没有毒的是大蛇（玄蛇）：不抓小兽，也不躲人，惹了它会一直追；绕到身后的用尾巴扫。
 */
public final class Snake extends WildBeast {
    private static final double TICKS_PER_SECOND = 20;
    private static final float LOOK_RANGE = 6;
    private static final float AVOID_RANGE = 6;
    private static final double AVOID_SPEED = 1;
    private static final double STROLL_SPEED = 0.6;
    private static final int SEARCH_INTERVAL = 60;
    /** 盘起来的淡入做完才能弹。 */
    private static final int COIL_TICKS = 10;
    /** 咬一口用掉毒囊里的几成。 */
    private static final double VENOM_PER_BITE = 0.5;
    /** 剩这么点毒就不起作用。 */
    private static final double LEAST_VENOM_SECONDS = 1;
    private static final double MOVING = 1e-3;
    /** 蝮蛇够得着多远，格；警戒和追咬的距离都按各自够得着的远近放大。 */
    private static final double SMALL_REACH = 1.4;
    /** 朝向和目标方向的夹角余弦低于这个，算在身后。 */
    private static final double BEHIND = -0.3;
    private static final EntityDataAccessor<Boolean> COILED =
            SynchedEntityData.defineId(Snake.class, EntityDataSerializers.BOOLEAN);

    private int coiledSince;
    private double venom = 1;
    private int venomAt;

    public Snake(EntityType<? extends Snake> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(COILED, false);
    }

    @Override
    protected void registerGoals() {
        var guard = new SnakeGuardGoal(this);
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, FLEE_SPEED) {
            @Override
            protected boolean shouldPanic() {
                return !busy() && fleeing();
            }
        });
        goalSelector.addGoal(2, guard);
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class, other -> !giant() && guard.tired(), AVOID_RANGE,
                AVOID_SPEED, FLEE_SPEED, EntitySelector.NO_CREATIVE_OR_SPECTATOR));
        goalSelector.addGoal(4, new SnakeHuntGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, STROLL_SPEED));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                return giant() && super.canUse();
            }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Animal.class, SEARCH_INTERVAL, true, false,
                (target, level) -> !giant() && !fleeing() && smallGame(target)));
    }

    /** 靠力气不靠毒的大蛇。 */
    public boolean giant() {
        return ((SerpentBuild) species().build()).venom().seconds() <= 0;
    }

    /** 比蝮蛇够得远几倍。 */
    double stretch() {
        return species().moves().stream().mapToDouble(BeastSpecies.Move::farthest).max().orElseThrow() / SMALL_REACH;
    }

    private static boolean smallGame(LivingEntity target) {
        return target.getType() == EntityTypes.RABBIT || target.getType() == EntityTypes.CHICKEN;
    }

    public boolean coiled() {
        return entityData.get(COILED);
    }

    /** 盘起来或松开。 */
    public void coil(boolean coiled) {
        if (coiled != coiled()) {
            entityData.set(COILED, coiled);
            coiledSince = tickCount;
        }
    }

    /** 对着 target 出招：前头的弹出去咬，身后的拿尾巴扫；还没盘好就先盘。返回这一下有没有打出去。 */
    boolean strikeAt(LivingEntity target) {
        coil(true);
        if (tickCount - coiledSince < COIL_TICKS || busy()) {
            return false;
        }
        var moves = wantedMoves(target, distanceTo(target), hasLineOfSight(target));
        if (moves.isEmpty()) {
            return false;
        }
        // 打击照身体和视线的朝向量，往前咬的那一刻要正对着。
        if (!behind(target)) {
            lookAt(target, 360, 360);
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
        }
        return BeastCasts.tryCast(this, target, moves).isPresent();
    }

    /** 只有会扫尾的蛇才分前后。 */
    private boolean behind(LivingEntity target) {
        Vec3 toward = target.position().subtract(position()).normalize();
        return species().moves().stream().anyMatch(BeastSpecies.Move::behind)
                && Vec3.directionFromRotation(0, yBodyRot).dot(toward) < BEHIND;
    }

    /** 张嘴咝一声。 */
    void hiss() {
        act(BeastAct.HISS);
        if (giant()) {
            sound(SoundEvents.FIRE_EXTINGUISH, 1.4F, 0.5F);
        } else {
            sound(SoundEvents.CAT_HISS_BABY.value(), 0.8F, 0.5F);
        }
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY(), getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    @Override
    List<String> wantedMoves(LivingEntity target, double distance, boolean clear) {
        var known = BeastCasts.known(this);
        boolean behind = behind(target);
        return !clear ? List.of() : species().moves().stream().filter(move -> move.behind() == behind)
                .filter(move -> distance >= move.nearest() && distance <= move.farthest())
                .map(move -> species().qualifiedId() + "_" + move.act()).filter(known::contains).toList();
    }

    @Override
    void startled(BeastAct act) {
        if (act == BeastAct.TAIL) {
            coil(true);
            sound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.5F);
        } else if (act == BeastAct.STRIKE) {
            coil(true);
            if (giant()) {
                sound(SoundEvents.EVOKER_FANGS_ATTACK, 1, 0.7F);
            } else {
                sound(SoundEvents.FOX_BITE, 0.7F, 1.4F);
            }
        }
    }

    @Override
    void bit(LivingEntity target, float taken) {
        super.bit(target, taken);
        if (taken > 0 && !giant() && act() == BeastAct.STRIKE && target.isAlive()) {
            envenom(target);
        }
    }

    private void envenom(LivingEntity target) {
        var gland = ((SerpentBuild) species().build()).venom();
        venom = Math.min(1, venom + (tickCount - venomAt) / TICKS_PER_SECOND / gland.refill());
        venomAt = tickCount;
        double seconds = gland.seconds() * venom * headShare();
        venom *= 1 - VENOM_PER_BITE;
        if (seconds >= LEAST_VENOM_SECONDS) {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, (int) (seconds * TICKS_PER_SECOND)), this);
        }
    }

    /** 头还剩几成血：伤得重，挤不出多少毒。 */
    private double headShare() {
        return VanillaDamageFabric.inspectBody(this).map(body -> {
            double whole = body.getStructure().getPartsList().stream().filter(part -> part.getId().equals("head"))
                    .findFirst().orElseThrow().getMaxHp();
            return body.getPartStatesList().stream().filter(part -> part.getId().equals("head")).findFirst()
                    .orElseThrow().getHp() / whole;
        }).orElse(1.0);
    }

    @Override
    public Optional<String> loopClip() {
        return coiled() ? Optional.of(species().clip("coil")) : Optional.empty();
    }

    /** 部位箱按伸直的身子量，歇着、游着、盘着各套一份轨迹。 */
    @Override
    PartPose restingPose() {
        String gait = getDeltaMovement().horizontalDistanceSqr() > MOVING ? "_walk" : "_idle";
        return species().tracks().pose(loopClip().orElse(species().id() + gait), 0);
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        // 没有脚。
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return giant() ? SoundEvents.STRIDER_HURT : SoundEvents.SILVERFISH_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return giant() ? SoundEvents.STRIDER_DEATH : SoundEvents.SILVERFISH_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return giant() ? 0.5F : 0.7F;
    }

    @Override
    protected float getSoundVolume() {
        return giant() ? 1.2F : 0.6F;
    }
}
