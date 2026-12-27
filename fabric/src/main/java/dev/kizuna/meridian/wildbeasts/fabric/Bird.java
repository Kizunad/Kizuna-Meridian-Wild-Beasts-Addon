package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.protocol.pb.BodyMessages.BodySnapshot;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.AvianAnatomy;
import dev.kizuna.meridian.wildbeasts.server.AvianBuild;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartPose;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 鸟：平时站着、走两步，隔一阵飞起来盘旋。猛禽抓兔子和鸡，人打它才还手；没有招的不还手，挨了打就飞走。
 * 飞得多快看胸肌、两翼的肌肉和伤；一边翅膀伤重就掉下来。
 * 在空里不受原版的走路和重力管，每刻由目标给一个去处，速度慢慢转过去。
 */
public final class Bird extends WildBeast {
    private static final double TICKS_PER_SECOND = 20;
    private static final float LOOK_RANGE = 8;
    private static final double STROLL_SPEED = 0.7;
    private static final int SEARCH_INTERVAL = 40;
    private static final int BODY_CHECK_TICKS = 10;
    private static final double LIFT_OFF_SPEED = 0.42;
    /** 翅膀的血剩不到这么多就飞不起来。 */
    private static final double CRIPPLED_WING = 0.3;
    private static final double WEAKEST = 0.55;
    private static final double STRONGEST = 1.35;
    private static final double FATIGUE_COST = 0.3;
    /** 每刻把速度往要去的方向拧多少。 */
    private static final double TURN = 0.14;
    private static final double DIVE_TURN = 0.4;
    /** 往上走得比这快就得扇翅膀，格每刻。 */
    private static final double CLIMBING = 0.04;
    /** 俯冲、滑翔来回切时至少隔这么久。 */
    private static final int MOTION_HOLD_TICKS = 9;
    private static final int LONGEST_FALL_TICKS = 100;
    private static final EntityDataAccessor<Byte> MOTION =
            SynchedEntityData.defineId(Bird.class, EntityDataSerializers.BYTE);
    private static final BirdMotion[] MOTIONS = BirdMotion.values();

    /** 挨打以后慌这么久。 */
    private static final int ALARM_TICKS = 200;
    private static final double RUN_SPEED = 1.5;

    /** 该跟着跳时手头有事，最多等这么久；一声长鸣是 40 刻。 */
    private static final int DANCE_WAIT_TICKS = 45;

    private boolean crippled;
    private int danceAt = -1;
    private double power = 1;
    private int liftOffAt = -1;
    private int motionSince;
    private int fallen;

    public Bird(EntityType<? extends Bird> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(MOTION, (byte) 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(3, new BirdFlightGoal(this));
        goalSelector.addGoal(5, new BirdHabitGoal(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, STROLL_SPEED));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, LOOK_RANGE));
        if (!predator()) {
            // 飞不起来时只能跑。
            goalSelector.addGoal(4, new PanicGoal(this, RUN_SPEED));
            return;
        }
        goalSelector.addGoal(2, new BirdHuntGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Animal.class, SEARCH_INTERVAL, true, false,
                (target, level) -> !level.isDarkOutside() && !fleeing() && !crippled && smallGame(target)));
    }

    /** 会出招的是猛禽。 */
    private boolean predator() {
        return !species().moves().isEmpty();
    }

    /** 不还手的鸟刚挨过打。 */
    boolean alarmed() {
        return !predator() && getLastHurtByMob() != null && tickCount - getLastHurtByMobTimestamp() < ALARM_TICKS;
    }

    /** 过 delay 刻跟着跳。 */
    void joinDance(int delay) {
        if (danceAt < 0 && BeastAct.DANCE.knownTo(species())) {
            danceAt = tickCount + delay;
        }
    }

    private static boolean smallGame(LivingEntity target) {
        return target.getType() == net.minecraft.world.entity.EntityTypes.RABBIT
                || target.getType() == net.minecraft.world.entity.EntityTypes.CHICKEN;
    }

    AvianBuild.Flight flight() {
        return ((AvianBuild) species().build()).flight();
    }

    public BirdMotion motion() {
        return MOTIONS[entityData.get(MOTION)];
    }

    private void motion(BirdMotion motion) {
        if (motion != motion()) {
            entityData.set(MOTION, (byte) motion.ordinal());
            motionSince = tickCount;
        }
    }

    boolean winged() {
        return motion().winged();
    }

    boolean canFly() {
        return !crippled && !isInWater();
    }

    /** 蹲一下再跳起来；离地由 {@link #tick} 按剪辑的时刻做。 */
    public void takeOff() {
        if (motion() == BirdMotion.GROUND && onGround() && liftOffAt < 0 && !busy()) {
            getNavigation().stop();
            act(BeastAct.TAKEOFF);
            liftOffAt = tickCount + flight().liftOffTicks();
        }
    }

    boolean takingOff() {
        return liftOffAt >= 0;
    }

    /** 往 goal 飞，speed 是格每秒；身子的朝向跟着速度走。 */
    void flyTo(Vec3 goal, double speed, boolean diving) {
        Vec3 away = goal.subtract(position());
        double distance = away.length();
        double step = Math.min(speed * power / TICKS_PER_SECOND, distance);
        Vec3 wanted = distance < 1e-3 ? Vec3.ZERO : away.scale(step / distance);
        Vec3 now = getDeltaMovement();
        Vec3 next = now.add(wanted.subtract(now).scale(diving ? DIVE_TURN : TURN));
        if (horizontalCollision) {
            next = next.add(0, 0.12, 0);
        }
        setDeltaMovement(next);
        if (next.horizontalDistanceSqr() > 1e-3) {
            face((float) (Mth.atan2(next.z, next.x) * Mth.RAD_TO_DEG) - 90);
        }
        BirdMotion wing = diving ? BirdMotion.STOOP : next.y > CLIMBING || next.length() < 0.12 ? BirdMotion.FLAP
                : BirdMotion.SOAR;
        if (diving || motion() == BirdMotion.STOOP || tickCount - motionSince >= MOTION_HOLD_TICKS) {
            motion(wing);
        }
    }

    private void face(float yaw) {
        setYRot(Mth.rotLerp(0.5F, getYRot(), yaw));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
    }

    /** 落到地上收翅。 */
    void touchDown() {
        setDeltaMovement(Vec3.ZERO);
        motion(BirdMotion.GROUND);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || !isAlive()) {
            return;
        }
        if (tickCount % BODY_CHECK_TICKS == 0) {
            VanillaDamageFabric.inspectBody(this).ifPresent(this::feelWings);
        }
        if (danceAt >= 0 && tickCount >= danceAt) {
            boolean free = motion() == BirdMotion.GROUND && onGround() && !takingOff() && !alarmed();
            // 正叫着、正啄着的先做完再跟上；等太久同伴都跳完了，就算了。
            if (!free || !busy() || tickCount - danceAt > DANCE_WAIT_TICKS) {
                danceAt = -1;
                if (free && !busy()) {
                    getNavigation().stop();
                    act(BeastAct.DANCE);
                }
            }
        }
        if (liftOffAt >= 0 && tickCount >= liftOffAt) {
            liftOffAt = -1;
            if (canFly()) {
                motion(BirdMotion.FLAP);
                setDeltaMovement(getDeltaMovement().add(getForward().x * 0.15, LIFT_OFF_SPEED, getForward().z * 0.15));
            }
        }
        if (winged() && !canFly()) {
            motion(BirdMotion.FALL);
        }
        if (motion() == BirdMotion.FALL && (onGround() || isInWater())) {
            touchDown();
        }
        if (motion() == BirdMotion.GROUND && !onGround() && !isInWater() && fallDistance > 1) {
            // 站的方块没了、从高处生出来：能飞就张开翅膀。
            motion(canFly() ? BirdMotion.FLAP : BirdMotion.FALL);
        }
    }

    /** 两翼剩多少血决定能不能飞；胸肌、两翼的爆发和疲劳决定飞多快。 */
    private void feelWings(BodySnapshot body) {
        double worst = 1;
        for (var part : body.getStructure().getPartsList()) {
            if (AvianAnatomy.WINGS.contains(part.getId())) {
                double hp = body.getPartStatesList().stream().filter(state -> state.getId().equals(part.getId()))
                        .findFirst().orElseThrow().getHp();
                worst = Math.min(worst, hp / part.getMaxHp());
            }
        }
        crippled = worst < CRIPPLED_WING;
        double burst = 0;
        double tired = 0;
        int count = 0;
        for (var tissue : body.getStructure().getTissuesList()) {
            if (tissue.getTagsList().contains(AvianAnatomy.TAG_FLIGHT_MUSCLE)) {
                var state = body.getTissueStatesList().stream().filter(each -> each.getId().equals(tissue.getId()))
                        .findFirst().orElseThrow();
                burst += tissue.getCapacity().getBurstWatts() * state.getHp() / tissue.getMaxHp();
                tired += state.getFatigue() / tissue.getFatigueCapacity();
                count++;
            }
        }
        var build = (AvianBuild) species().build();
        double usual = build.breast().burst() + 2 * build.wing().burst();
        power = Math.clamp(Math.sqrt(burst / usual) * (1 - FATIGUE_COST * tired / count), WEAKEST, STRONGEST);
    }

    /** 飞行的力气，1 是没练过、没伤、不累的样子。 */
    double power() {
        return power;
    }

    @Override
    public void travel(Vec3 input) {
        if (winged() && isAlive()) {
            move(MoverType.SELF, getDeltaMovement());
        } else {
            super.travel(input);
        }
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        // 只有翅膀废了直掉下来才摔得着。
        return crippled && super.causeFallDamage(distance, multiplier, source);
    }

    @Override
    List<String> wantedMoves(LivingEntity target, double distance, boolean clear) {
        String act = winged() ? "strike" : "peck";
        var known = BeastCasts.known(this);
        return !clear ? List.of() : species().moves().stream()
                .filter(move -> move.act().equals(act) && distance >= move.nearest() && distance <= move.farthest())
                .map(move -> species().qualifiedId() + "_" + move.act()).filter(known::contains).toList();
    }

    @Override
    void startled(BeastAct act) {
        if (act == BeastAct.STRIKE) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.PHANTOM_SWOOP, SoundSource.HOSTILE, 0.8F, 1.5F);
        }
    }

    @Override
    BeastAct hurtAct(boolean fromLeft) {
        boolean aloft = motion() != BirdMotion.GROUND;
        return fromLeft ? aloft ? BeastAct.AIR_HURT_LEFT : BeastAct.HURT_LEFT
                : aloft ? BeastAct.AIR_HURT_RIGHT : BeastAct.HURT_RIGHT;
    }

    /** 死在半空先掉下来，着了地才做倒毙。 */
    @Override
    boolean stillFalling() {
        if (motion() == BirdMotion.GROUND) {
            return false;
        }
        motion(BirdMotion.FALL);
        if (onGround() || isInWater() || ++fallen > LONGEST_FALL_TICKS) {
            motion(BirdMotion.GROUND);
            return false;
        }
        return true;
    }

    @Override
    public Optional<String> loopClip() {
        return motion() == BirdMotion.GROUND ? Optional.empty() : Optional.of(motion().clip(species()));
    }

    /** 鸟的部位箱按展翅量，站着也要套一份站姿的轨迹。转头由剪辑管，箱子不另转。 */
    @Override
    PartPose restingPose() {
        return species().tracks().pose(motion().clip(species()), 0);
    }

    @Override
    public void playAmbientSound() {
        super.playAmbientSound();
        if (motion() == BirdMotion.GROUND && !busy() && !isAggressive() && level() instanceof ServerLevel) {
            act(BeastAct.CALL);
        }
    }

    @Override
    public int getAmbientSoundInterval() {
        return 400;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return BirdVoice.of(species()).call();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PARROT_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PARROT_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return BirdVoice.of(species()).pitch();
    }

    @Override
    protected float getSoundVolume() {
        return 0.7F;
    }
}
