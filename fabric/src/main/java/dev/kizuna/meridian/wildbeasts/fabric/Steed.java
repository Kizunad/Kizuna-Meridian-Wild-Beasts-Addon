package dev.kizuna.meridian.wildbeasts.fabric;

import com.mojang.serialization.Codec;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.Mount;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * 骑得的兽。穿了鞍具才上得去，也不再躲人。
 *
 * <p>没上过鞍的生马要先拿绳子套住，才肯让人上鞍；潜行空手点一下卸鞍。镖局鞍挂着两个包，潜行时手里拿着东西点一下打开，
 * 腾空了才卸得下来。</p>
 *
 * <p>往前走一秒后自己换成小跑，按住疾跑键就奔；奔跑费气力，跑乏了只肯走，歇回四成才肯再快。
 * 位置由骑手那一端推算（和原版的马一样），走哪一档、还剩多少气力由服务端定。</p>
 */
public final class Steed extends SoloBeast implements PlayerRideableJumping {
    /** 骑手要的那一档。 */
    public enum Pace { WALK, TROT, RUN }

    private static final Pace[] PACES = Pace.values();
    private static final int TICKS_PER_SECOND = 20;
    /** 移动速度属性是 1 时，平地上每秒走多少格。 */
    private static final double BLOCKS_PER_SPEED = 44;
    private static final int TROT_AFTER_TICKS = TICKS_PER_SECOND;
    /** 奔一秒费的气力，要小跑这么多秒、走或站这么多秒才歇得回来。 */
    private static final double TROT_REST = 6;
    private static final double WALK_REST = 2;
    private static final double RECOVERED = 0.4;
    private static final int PANT_TICKS = 40;
    private static final float BACKWARD = 0.4F;
    private static final double JUMP = 0.62;
    private static final double SAFE_FALL = 6;
    /** 每刻最多转多少度：跑得越快，弯转得越大。 */
    private static final float[] TURN = {14, 11, 7};
    /** 官马鞍合身，奔起来少费一成气力；战马甲沉，奔起来慢一成。 */
    private static final double OFFICIAL_EFFORT = 0.9;
    private static final double BARDING_RUN = 0.9;
    private static final int BAG_ROWS = 2;
    private static final int BAG_SLOTS = BAG_ROWS * 9;
    private static final String TACK_KEY = "Tack";
    private static final String GENTLED_KEY = "Gentled";
    private static final String BAGS_KEY = "Bags";
    private static final String SPENT_KEY = "Spent";
    private static final EntityDataAccessor<String> TACK =
            SynchedEntityData.defineId(Steed.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> PACE =
            SynchedEntityData.defineId(Steed.class, EntityDataSerializers.BYTE);

    /** 已经费掉的气力，单位是奔跑的秒数。 */
    private double spent;
    private boolean winded;
    private int going;
    /** 有人给它上过鞍、骑过，不再躲人，也不会自己消失。走失的鞍马在有人碰它以前不算。 */
    private boolean gentled;
    private final SimpleContainer bags = new SimpleContainer(BAG_SLOTS) {
        @Override
        public boolean stillValid(Player player) {
            return isAlive() && Tack.ESCORT.on(tack()) && player.isWithinEntityInteractionRange(Steed.this, 4);
        }
    };
    /** 骑手那一端：起跳键松开时蓄了几成，还没跳。 */
    private float leap;

    public Steed(EntityType<? extends Steed> type, Level level) {
        super(type, level);
    }

    static AttributeSupplier.Builder attributes(BeastSpecies species) {
        return WildBeast.attributes(species).add(Attributes.STEP_HEIGHT, 1).add(Attributes.JUMP_STRENGTH, JUMP)
                .add(Attributes.SAFE_FALL_DISTANCE, SAFE_FALL);
    }

    private Mount mount() {
        return species().mount().orElseThrow();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TACK, "");
        builder.define(PACE, (byte) 0);
    }

    @Override
    public List<String> tack() {
        String worn = entityData.get(TACK);
        return worn.isEmpty() ? List.of() : List.of(worn.split(","));
    }

    /** 换成这几套；配不上的不收。返回收下的。 */
    public List<String> dress(List<String> kinds) {
        var fitting = wear(kinds);
        gentled |= !fitting.isEmpty();
        return fitting;
    }

    private List<String> wear(List<String> kinds) {
        var fitting = new LinkedHashSet<>(kinds);
        fitting.retainAll(mount().tack());
        entityData.set(TACK, String.join(",", fitting));
        if (fitting.isEmpty()) {
            ejectPassengers();
        }
        if (!fitting.contains(Tack.ESCORT.kind())) {
            spillBags();
        }
        return List.copyOf(fitting);
    }

    /** 走失的鞍马：带着这一套，还没有人碰过。 */
    void stray(String kind) {
        wear(List.of(kind));
    }

    /** 镖局鞍上挂的两个包。 */
    SimpleContainer bags() {
        return bags;
    }

    private void spillBags() {
        var held = bags.removeAllItems();
        if (level() instanceof ServerLevel server) {
            held.forEach(stack -> spawnAtLocation(server, stack));
        }
    }

    /** 有主的马：不占野兽的名额，也不会自己消失。 */
    @Override
    boolean kept() {
        return gentled;
    }

    public Pace pace() {
        return PACES[entityData.get(PACE)];
    }

    /** 跑乏了，正喘着。 */
    public boolean winded() {
        return winded;
    }

    @Override
    boolean shuns() {
        return !gentled && tack().isEmpty();
    }

    @Override
    public boolean requiresCustomPersistence() {
        return super.requiresCustomPersistence() || gentled;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !hasPassenger(target) && super.canAttack(target);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.store(TACK_KEY, Codec.STRING.listOf(), tack());
        output.putDouble(SPENT_KEY, spent);
        output.putBoolean(GENTLED_KEY, gentled);
        ContainerHelper.saveAllItems(output.child(BAGS_KEY), bags.getItems());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        // 鞍具表改过的话，存档里不认得的就丢掉。
        wear(input.read(TACK_KEY, Codec.STRING.listOf()).orElse(List.of()));
        gentled = input.getBooleanOr(GENTLED_KEY, false);
        bags.clearContent();
        ContainerHelper.loadAllItems(input.childOrEmpty(BAGS_KEY), bags.getItems());
        spent = Math.clamp(input.getDoubleOr(SPENT_KEY, 0), 0, mount().breath());
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!isAlive()) {
            return super.mobInteract(player, hand);
        }
        if (held.getItem() instanceof TackItem item) {
            if (!level().isClientSide()) {
                saddle(player, held, item.tack());
            }
            return InteractionResult.SUCCESS;
        }
        if (tack().isEmpty() || isVehicle()) {
            return super.mobInteract(player, hand);
        }
        if (player.isSecondaryUseActive()) {
            if (!held.isEmpty() && !Tack.ESCORT.on(tack())) {
                return super.mobInteract(player, hand);
            }
            if (!level().isClientSide()) {
                if (held.isEmpty() && bags.isEmpty()) {
                    unsaddle(player);
                } else {
                    openBags(player);
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (!level().isClientSide()) {
            getNavigation().stop();
            setTarget(null);
            gentled |= player.startRiding(this);
        }
        return InteractionResult.SUCCESS;
    }

    /** 换上手里这套，原来的还给人。 */
    private void saddle(Player player, ItemStack held, Tack tack) {
        String refusal = !mount().tack().contains(tack.kind()) ? "unfit"
                : tack.on(tack()) ? "same"
                : isVehicle() ? "ridden"
                : !bags.isEmpty() ? "bags"
                : shuns() && !isLeashed() ? "wild" : null;
        if (refusal != null) {
            tell(player, refusal);
            return;
        }
        var before = tack();
        dress(List.of(tack.kind()));
        held.consume(1, player);
        giveBack(player, before);
        getNavigation().stop();
        playSound((tack == Tack.BARDING ? SoundEvents.HORSE_ARMOR : SoundEvents.HORSE_SADDLE).value(), 0.5F, 1);
    }

    private void unsaddle(Player player) {
        var before = tack();
        gentled = true;
        wear(List.of());
        giveBack(player, before);
        playSound((Tack.BARDING.on(before) ? SoundEvents.HORSE_ARMOR_UNEQUIP : SoundEvents.SADDLE_UNEQUIP).value(),
                0.5F, 1);
    }

    private static void giveBack(Player player, List<String> kinds) {
        kinds.stream().flatMap(kind -> Tack.of(kind).stream()).forEach(tack ->
                player.getInventory().placeItemBackInInventory(new ItemStack(WildBeastItems.tack(tack))));
    }

    private void openBags(Player player) {
        gentled = true;
        player.openMenu(new SimpleMenuProvider((id, inventory, opener) ->
                new ChestMenu(MenuType.GENERIC_9x2, id, inventory, bags, BAG_ROWS),
                Component.translatable("container." + WildBeastContent.NAMESPACE + ".saddle_bags")));
    }

    private static void tell(Player player, String what) {
        player.sendOverlayMessage(Component.translatable("message." + WildBeastContent.NAMESPACE + ".tack." + what));
    }

    @Override
    protected void dropEquipment(ServerLevel level) {
        super.dropEquipment(level);
        tack().stream().flatMap(kind -> Tack.of(kind).stream())
                .forEach(tack -> spawnAtLocation(level, new ItemStack(WildBeastItems.tack(tack))));
        wear(List.of());
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return !tack().isEmpty() && getFirstPassenger() instanceof Player rider ? rider
                : super.getControllingPassenger();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && isAlive()) {
            choosePace();
        }
    }

    private void choosePace() {
        var input = getControllingPassenger() instanceof ServerPlayer rider ? rider.getLastClientInput()
                : net.minecraft.world.entity.player.Input.EMPTY;
        going = input.forward() ? going + 1 : 0;
        Pace pace = going == 0 || winded ? Pace.WALK : input.sprint() ? Pace.RUN
                : going > TROT_AFTER_TICKS ? Pace.TROT : Pace.WALK;
        double breath = mount().breath() * condition();
        spent = Math.clamp(spent + switch (pace) {
            case RUN -> Tack.OFFICIAL.on(tack()) ? OFFICIAL_EFFORT : 1;
            case TROT -> -1 / TROT_REST;
            case WALK -> -1 / WALK_REST;
        } / TICKS_PER_SECOND, 0, breath);
        winded = spent >= breath || winded && spent > breath * (1 - RECOVERED);
        if (winded && tickCount % PANT_TICKS == 0) {
            playSound(SoundEvents.HORSE_BREATHE, 1, getVoicePitch());
        }
        entityData.set(PACE, (byte) pace.ordinal());
    }

    /** 腿伤、疲劳这些由身体那边落在移动速度上，三档和气力都跟着它打折。 */
    private double condition() {
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        return speed == null ? 1 : Math.clamp(speed.getValue() / speed.getBaseValue(), 0.05, 1.5);
    }

    private double blocksPerSecond() {
        return switch (pace()) {
            case WALK -> mount().walk();
            case TROT -> mount().trot();
            case RUN -> mount().run() * (Tack.BARDING.on(tack()) ? BARDING_RUN : 1);
        };
    }

    @Override
    protected float getRiddenSpeed(Player rider) {
        return (float) (blocksPerSecond() * condition() / BLOCKS_PER_SPEED);
    }

    @Override
    protected Vec3 getRiddenInput(Player rider, Vec3 travel) {
        // 扬着前蹄、挨了一下的时候站着不动。
        if (onGround() && busy()) {
            return Vec3.ZERO;
        }
        float ahead = rider.zza;
        return new Vec3(0, 0, ahead > 0 ? 1 : ahead < 0 ? -BACKWARD : 0);
    }

    @Override
    protected void tickRidden(Player rider, Vec3 travel) {
        super.tickRidden(rider, travel);
        float limit = TURN[pace().ordinal()];
        float yaw = getYRot() + Mth.clamp(Mth.wrapDegrees(rider.getYRot() - getYRot()), -limit, limit);
        setRot(yaw, rider.getXRot() * 0.5F);
        yBodyRot = getYRot();
        yHeadRot = getYRot();
        yRotO = yHeadRot;
        if (isLocalInstanceAuthoritative() && onGround() && leap > 0) {
            if (travel.z > 0) {
                // 地面的摩擦已经吃掉小一半速度，起跳时补回这一档该有的，不然一腾空就顿一下。
                setDeltaMovement(Vec3.directionFromRotation(0, getYRot())
                        .scale(blocksPerSecond() * condition() / SharedConstants.TICKS_PER_SECOND)
                        .add(0, getJumpPower(leap), 0));
                needsSync = true;
            }
            leap = 0;
        }
    }

    /** 骑手那一端：起跳键松开了。 */
    @Override
    public void onPlayerJump(int percent) {
        leap = getPlayerJumpPendingScale(percent);
    }

    @Override
    public boolean canJump() {
        return !tack().isEmpty();
    }

    /** 服务端：往前走着是跳，站着是扬前蹄。 */
    @Override
    public void handleStartJump(int percent) {
        if (getControllingPassenger() instanceof ServerPlayer rider && rider.getLastClientInput().forward()) {
            playSound(SoundEvents.HORSE_JUMP, 0.5F, getVoicePitch());
        } else if (onGround() && !busy()) {
            perform(BeastAct.REAR);
            playSound(BeastVoice.of(species()).strike(), 1, getVoicePitch());
        }
    }

    @Override
    public void handleStopJump() { }

    /** 坐在鞍上；马做整段动作时跟着胸背一起抬、一起落。 */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        Vec seat = mount().seat();
        if (act() != BeastAct.NONE) {
            seat = partPose().of("chest").apply(seat);
        }
        return new Vec3(seat.x(), seat.y(), seat.z()).scale(scale).yRot(-yBodyRot * Mth.DEG_TO_RAD);
    }
}
