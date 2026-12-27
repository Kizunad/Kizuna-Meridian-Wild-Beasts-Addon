package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.fabric.hitbox.HeadTurn;
import dev.kizuna.meridian.wildbeasts.fabric.hitbox.PartedBeast;
import dev.kizuna.meridian.wildbeasts.server.BeastRank;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartPose;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
/**
 * 野兽的公共部分：动作的同步和收放、受击倒毙、部位箱、怕火和逃命。身体、部位和经脉由类人宿主照管。
 * 性子和出招由子类写。
 */
public abstract class WildBeast extends PathfinderMob implements PartedBeast {
    private static final double FOLLOW_RANGE = 24;
    private static final double TICKS_PER_SECOND = 20;
    protected static final double FLEE_SPEED = 1.3;
    /** 伤到这个份上就逃。 */
    private static final double FLEE_HEALTH = 0.35;
    /** 招提前断了：剪辑还剩这么多刻以上就停下来。 */
    private static final int CUT_SHORT_TICKS = 4;
    /** 倒毙剪辑 1.8 秒，躺一会儿再消失。 */
    private static final int CORPSE_TICKS = 50;
    /** 身体由宿主晚一两刻才绑上，隔这么久看一次是哪一档。 */
    private static final int RANK_CHECK_TICKS = 5;
    private static final Logger LOG = LoggerFactory.getLogger("meridian_wild_beasts");
    /** 隔多久低一次头；按编号错开，一群狼不会一起低头。 */
    private static final int IDLE_EVERY_TICKS = 480;
    private static final int IDLE_OFFSET_TICKS = 53;
    private static final double STILL_SQUARED = 1e-4;
    private static final BeastAct[] ACTS = BeastAct.values();
    private static final BeastRank[] RANKS = BeastRank.values();
    private static final EntityDataAccessor<Byte> ACT =
            SynchedEntityData.defineId(WildBeast.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Long> ACT_START =
            SynchedEntityData.defineId(WildBeast.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> STALKING =
            SynchedEntityData.defineId(WildBeast.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> RANK =
            SynchedEntityData.defineId(WildBeast.class, EntityDataSerializers.BYTE);
    private String castId = "";
    private boolean bit;
    private int cowedUntil;
    private boolean ranked;
    /** 父类构造时就要用，那时字段还没轮到赋值，所以不写初值、用到时再查。 */
    private BeastSpecies species;

    protected WildBeast(EntityType<? extends WildBeast> type, Level level) {
        super(type, level);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new BeastNavigation(this, level);
    }

    static AttributeSupplier.Builder attributes(BeastSpecies species) {
        var temper = species.temper();
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, temper.health())
                .add(Attributes.MOVEMENT_SPEED, temper.speed()).add(Attributes.ATTACK_DAMAGE, temper.bite())
                .add(Attributes.FOLLOW_RANGE, FOLLOW_RANGE);
    }

    public final BeastSpecies species() {
        if (species == null) {
            species = WildBeastEntities.species(getType());
        }
        return species;
    }

    /** 此刻想放、也会的招，按先后；出不出得来由功法库判。 */
    abstract List<String> wantedMoves(LivingEntity target, double distance, boolean clear);

    /** 起了一招：出声。 */
    abstract void startled(BeastAct act);

    /** 挨打做哪个受击。 */
    BeastAct hurtAct(boolean fromLeft) {
        return fromLeft ? BeastAct.HURT_LEFT : BeastAct.HURT_RIGHT;
    }

    /** 死了还在往下掉：掉完再倒毙。 */
    boolean stillFalling() {
        return false;
    }

    /** 飞着、盘着时循环播哪段；平常在地上返回空，按步速挑。两端都能问。 */
    public Optional<String> loopClip() {
        return Optional.empty();
    }

    /** 没在做一次性动作时部位箱怎么摆。 */
    PartPose restingPose() {
        Vec neck = species().shape().neckRoot();
        double speed = Math.hypot(getX() - xo, getZ() - zo) * TICKS_PER_SECOND / getScale();
        return species().stride(speed, stalking())
                .map(clip -> HeadTurn.of(this, neck, species().tracks().stride(clip)))
                .orElseGet(() -> HeadTurn.of(this, neck));
    }

    /** 出招期间每刻一次，{@code elapsed} 是起手以后过了几刻。 */
    void striking(BeastAct act, long elapsed) { }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ACT, (byte) 0);
        builder.define(ACT_START, 0L);
        builder.define(STALKING, false);
        builder.define(RANK, (byte) 0);
    }

    /** 身上穿着哪几套鞍具，先穿的在前；骑不得的没有。 */
    public List<String> tack() {
        return List.of();
    }

    /** 有主的，不占野兽的名额。 */
    boolean kept() {
        return false;
    }

    /** 哪一档；画面按它挑模型。 */
    public final BeastRank rank() {
        return RANKS[entityData.get(RANK)];
    }

    private void checkRank() {
        VanillaDamageFabric.inspectBody(this).map(HumanoidTier::of).map(WildBeastsFabric::rank).ifPresent(rank -> {
            entityData.set(RANK, (byte) rank.ordinal());
            var size = getAttribute(Attributes.SCALE);
            if (size != null) {
                size.setBaseValue(species().shape().size(rank));
            }
            ranked = true;
        });
    }

    @Override
    public boolean requiresCustomPersistence() {
        return super.requiresCustomPersistence() || isLeashed();
    }

    /** 从这一刻起做这个动作；只在服务端调。没有这段剪辑的不做，记一条日志，不让整个世界跟着停。 */
    public void act(BeastAct act) {
        if (act != BeastAct.NONE && !act.knownTo(species())) {
            LOG.warn("{} 没有 {} 这个动作", species().id(), act);
            return;
        }
        entityData.set(ACT_START, level().getGameTime());
        entityData.set(ACT, (byte) act.ordinal());
    }

    /** 不经功法库、自己做一个动作：先忘掉上一招，免得被当成招断了停下来。 */
    void perform(BeastAct act) {
        castId = "";
        act(act);
    }

    /** 此刻在做的动作；做完了就是 NONE。两端都能问。 */
    public BeastAct act() {
        BeastAct act = ACTS[entityData.get(ACT)];
        return act.running(species(), level().getGameTime() - actStart()) ? act : BeastAct.NONE;
    }

    public long actStart() {
        return entityData.get(ACT_START);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && isAlive()) {
            if (!ranked && tickCount % RANK_CHECK_TICKS == 0) {
                checkRank();
            }
            followCast();
            idle();
        }
    }

    private void idle() {
        BeastAct own = species().grazes() ? BeastAct.GRAZE : BeastAct.SNIFF;
        boolean still = getDeltaMovement().horizontalDistanceSqr() < STILL_SQUARED && getTarget() == null
                && !isAggressive() && !stalking() && !isVehicle();
        BeastAct now = act();
        if (now == own && !still) {
            act(BeastAct.NONE);
        } else if (now == BeastAct.NONE && still && own.knownTo(species())
                && Math.floorMod(level().getGameTime() + (long) getId() * IDLE_OFFSET_TICKS, IDLE_EVERY_TICKS) == 0) {
            act(own);
        }
    }

    /** 动作跟着功法库走：谁让它放的（自己、命令、测试）都一样播。 */
    private void followCast() {
        var running = BeastCasts.running(this);
        BeastAct act = act();
        if (running.isPresent() && !running.get().castId().equals(castId)) {
            castId = running.get().castId();
            bit = false;
            BeastAct started = BeastAct.of(species(), running.get().technique());
            if (started.knownTo(species())) {
                act(started);
                startled(started);
            }
            return;
        }
        if (!act.strike() || castId.isEmpty()) {
            return;
        }
        long elapsed = level().getGameTime() - actStart();
        if (running.isEmpty()) {
            if (act.seconds(species()) * TICKS_PER_SECOND - elapsed > CUT_SHORT_TICKS) {
                act(BeastAct.NONE);
            }
        } else {
            striking(act, elapsed);
        }
    }

    /** 自己这一招打着 target 了；全挡下来的 taken 是 0。 */
    void bit(LivingEntity target, float taken) {
        bit = true;
    }

    final boolean hasBitten() {
        return bit;
    }

    /** 正在出招、受击或收势，不能另做别的。 */
    boolean busy() {
        BeastAct act = act();
        return act != BeastAct.NONE && !act.idle();
    }

    /** 这一招是不是往身后打的。 */
    boolean strikesBehind(String technique) {
        BeastAct act = BeastAct.of(species(), technique);
        return species().moves().stream().anyMatch(move -> move.behind() && act.clip(species()).equals(species().clip(move.act())));
    }

    boolean fleeing() {
        return getHealth() < getMaxHealth() * FLEE_HEALTH;
    }

    void cow(int ticks) {
        cowedUntil = tickCount + ticks;
    }

    boolean cowed() {
        return tickCount < cowedUntil;
    }

    void setStalking(boolean stalking) {
        entityData.set(STALKING, stalking);
    }

    /** 低伏着往前摸；画面用。 */
    public boolean stalking() {
        return entityData.get(STALKING);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        // 和平难度只逃不打。
        return level().getDifficulty() != Difficulty.PEACEFUL && super.canAttack(target);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // 先记来处：打完可能已经死了、挪了。
        boolean fromLeft = fromLeft(source);
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && isAlive() && !act().steady()) {
            act(hurtAct(fromLeft));
        }
        return hurt;
    }

    private boolean fromLeft(DamageSource source) {
        Vec3 origin = source.getSourcePosition();
        if (origin == null) {
            return random.nextBoolean();
        }
        // 身体朝 yaw 时，左手方向是 (cos yaw, sin yaw)。
        double yaw = Math.toRadians(yBodyRot);
        return (origin.x - getX()) * Math.cos(yaw) + (origin.z - getZ()) * Math.sin(yaw) > 0;
    }

    @Override
    public void die(DamageSource source) {
        // 死后身体就交还了，档和领头要趁现在看。
        String deed = level().isClientSide() ? "" : BeastDeeds.of(this);
        super.die(source);
        if (!level().isClientSide() && isDeadOrDying()) {
            act(stillFalling() ? BeastAct.NONE : BeastAct.DEATH);
            BeastDeeds.slain(this, deed);
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        super.dropCustomDeathLoot(level, source, byPlayer);
        VanillaDamageFabric.inspectBody(this).map(HumanoidTier::of)
                .ifPresent(tier -> dropFromLootTable(level, source, byPlayer, WildBeastItems.loot(species(), tier)));
    }

    @Override
    protected void tickDeath() {
        if (!level().isClientSide() && act() != BeastAct.DEATH) {
            if (stillFalling()) {
                return;
            }
            act(BeastAct.DEATH);
        }
        // 原版一秒就收走，倒毙还没播完。
        deathTime++;
        if (deathTime >= CORPSE_TICKS && !level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, net.minecraft.world.entity.EntityEvent.POOF);
            remove(Entity.RemovalReason.KILLED);
        }
    }

    @Override
    public PartHitboxes partHitboxes() {
        return species().build().hitboxes();
    }

    @Override
    public PartPose partPose() {
        BeastAct act = act();
        return act == BeastAct.NONE ? restingPose()
                : species().tracks().pose(act.clip(species()),
                        (level().getGameTime() - actStart()) / TICKS_PER_SECOND);
    }
}
