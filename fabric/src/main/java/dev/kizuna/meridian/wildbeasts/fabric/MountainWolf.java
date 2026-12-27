package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.WolfMoves;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import net.minecraft.world.entity.animal.wolf.WolfSoundVariant;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
/** 山狼：成群，白天避人，夜里围猎，会嚎。 */
public final class MountainWolf extends WildBeast {
    private static final float LOOK_RANGE = 8;
    private static final double AVOID_SPEED = 0.9;
    private static final float AVOID_RANGE = 10;
    private static final int SEARCH_INTERVAL = 20;
    private static final double PACK_RANGE = 24;
    /** 嚎了一秒半，声音起来了，同伴才动。 */
    private static final int RALLY_TICK = 30;
    private static final int RALLY_SPEED_TICKS = 160;
    /** 扑咬 0.75 秒合口，再过两刻还没咬着就算扑空。 */
    private static final int POUNCE_MISS_TICK = 17;
    /** 群散了以后多久不敢再打主意。 */
    private static final int SCATTER_TICKS = 600;
    private static final String PACK_KEY = "wild_beast_pack";
    private static final WolfSoundVariant.WolfSoundSet VOICE =
            SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.ANGRY).adultSounds();
    private BeastPack pack;

    public MountainWolf(EntityType<? extends MountainWolf> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, FLEE_SPEED) {
            @Override
            protected boolean shouldPanic() {
                return !busy() && (fleeing() || super.shouldPanic() && getTarget() == null);
            }
        });
        goalSelector.addGoal(2, new BeastHuntGoal(this));
        // 白天避人；被火吓退的也先躲开。
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class,
                other -> getTarget() == null && (cowed() || !level().isDarkOutside()), AVOID_RANGE, AVOID_SPEED,
                FLEE_SPEED, EntitySelector.NO_CREATIVE_OR_SPECTATOR));
        goalSelector.addGoal(5, new FollowPackGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        // 夜里才主动，对方守着火就不敢。
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, SEARCH_INTERVAL, true, false,
                (target, level) -> !cowed() && !fleeing() && level.isDarkOutside() && !FireFear.nearFire(target)));
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable(PACK_KEY, BeastPack.CODEC, pack);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        pack = input.read(PACK_KEY, BeastPack.CODEC).orElse(null);
    }

    void join(BeastPack joined) {
        pack = joined;
    }

    /** 自己出来的狼都有群；刷怪蛋和命令生的没有，返回 null。 */
    BeastPack pack() {
        return pack;
    }

    @Override
    List<String> wantedMoves(LivingEntity target, double distance, boolean clear) {
        return WolfMoves.candidates(new WolfMoves.Situation(BeastCasts.known(this), distance, clear,
                idlePackmates(target)));
    }

    @Override
    void striking(BeastAct act, long elapsed) {
        if (act == BeastAct.POUNCE && elapsed == POUNCE_MISS_TICK && !hasBitten()) {
            act(BeastAct.LAND);
        } else if (act == BeastAct.HOWL && elapsed == RALLY_TICK) {
            rally();
        }
    }

    @Override
    void startled(BeastAct act) {
        var voice = act == BeastAct.HOWL ? VOICE.whineSound() : VOICE.growlSound();
        // 嚎叫压低拉长，远处也听得见。
        level().playSound(null, getX(), getY(), getZ(), voice.value(), SoundSource.HOSTILE,
                act == BeastAct.HOWL ? 3 : 1, act == BeastAct.HOWL ? 0.55F : 0.8F);
    }

    /** 附近闲着的同伴一起盯上同一个目标，跑快一阵。 */
    private void rally() {
        LivingEntity target = getTarget();
        for (var mate : packmates()) {
            if (target != null && mate.getTarget() == null && !mate.fleeing() && !mate.cowed()
                    && mate.canAttack(target)) {
                mate.setTarget(target);
            }
            mate.addEffect(new MobEffectInstance(MobEffects.SPEED, RALLY_SPEED_TICKS), this);
        }
        addEffect(new MobEffectInstance(MobEffects.SPEED, RALLY_SPEED_TICKS), this);
    }

    private List<MountainWolf> packmates() {
        return level().getEntitiesOfClass(MountainWolf.class, getBoundingBox().inflate(PACK_RANGE),
                mate -> mate != this && mate.isAlive());
    }

    int idlePackmates(LivingEntity target) {
        return (int) packmates().stream().filter(mate -> mate.getTarget() == null && !mate.fleeing()).count();
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return VOICE.ambientSound().value();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return VOICE.hurtSound().value();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return VOICE.deathSound().value();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide() && isDeadOrDying()) {
            breakPack();
        }
    }

    /** 狼群里领头、又通了真炁的那只，长牙只长在它嘴里。 */
    boolean isAgedLeader() {
        return pack != null && pack.leader().equals(getUUID())
                && VanillaDamageFabric.inspectBody(this).map(HumanoidTier::of).filter(HumanoidTier.TRUE_QI::equals).isPresent();
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        super.dropCustomDeathLoot(level, source, byPlayer);
        if (isAgedLeader()) {
            dropFromLootTable(level, source, byPlayer, WildBeastItems.LEADER_LOOT);
        }
    }

    private void breakPack() {
        if (pack == null) {
            return;
        }
        var left = packmates().stream().filter(mate -> mate.pack != null && mate.pack.id().equals(pack.id())).toList();
        if (pack.breaks(getUUID(), left.size())) {
            for (var mate : left) {
                mate.setTarget(null);
                mate.cow(SCATTER_TICKS);
            }
        }
    }
}
