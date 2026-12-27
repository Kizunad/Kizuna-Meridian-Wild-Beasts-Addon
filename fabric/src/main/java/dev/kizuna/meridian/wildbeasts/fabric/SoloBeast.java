package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.List;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 独来独往的兽。会哪些招、什么时候放、夜里主不主动，都在物种数据里。 */
public class SoloBeast extends WildBeast {
    private static final float LOOK_RANGE = 8;
    private static final float AVOID_RANGE = 8;
    private static final double AVOID_SPEED = 0.9;
    private static final double STROLL_SPEED = 0.7;
    private static final int SEARCH_INTERVAL = 20;
    /** 视线和目标方向的夹角余弦低于这个，算在身后。 */
    private static final double BEHIND = -0.3;

    public SoloBeast(EntityType<? extends SoloBeast> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, FLEE_SPEED) {
            @Override
            protected boolean shouldPanic() {
                return !busy() && fleeing();
            }
        });
        goalSelector.addGoal(2, new BeastHuntGoal(this));
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class,
                other -> shuns() && getTarget() == null && (cowed() || !hungry()), AVOID_RANGE, AVOID_SPEED, FLEE_SPEED,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, STROLL_SPEED));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, SEARCH_INTERVAL, true, false,
                (target, level) -> hungry() && !cowed() && !fleeing() && !FireFear.nearFire(target)));
    }

    /** 见了人躲不躲。 */
    boolean shuns() {
        return true;
    }

    /** 夜里才主动找人。 */
    private boolean hungry() {
        return species().temper().hunts() && level().isDarkOutside();
    }

    @Override
    List<String> wantedMoves(LivingEntity target, double distance, boolean clear) {
        if (!clear) {
            return List.of();
        }
        var known = BeastCasts.known(this);
        Vec3 toward = target.position().subtract(position()).normalize();
        boolean behind = Vec3.directionFromRotation(0, yBodyRot).dot(toward) < BEHIND;
        return species().moves().stream()
                .filter(move -> distance >= move.nearest() && distance <= move.farthest() && move.behind() == behind)
                .map(move -> species().technique(move.act())).filter(known::contains).toList();
    }

    @Override
    void startled(BeastAct act) {
        boolean loud = act == BeastAct.ROAR;
        level().playSound(null, getX(), getY(), getZ(), loud ? SoundEvents.RAVAGER_ROAR : BeastVoice.of(species()).strike(),
                SoundSource.HOSTILE, loud ? 2 : 1, getVoicePitch() * (loud ? 0.9F : 1));
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return BeastVoice.of(species()).ambient();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return BeastVoice.of(species()).hurt();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return BeastVoice.of(species()).death();
    }

    @Override
    public float getVoicePitch() {
        return BeastVoice.of(species()).pitch();
    }
}
