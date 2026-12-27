package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.humanoid.fabric.HumanoidSpeciesBirths;
import dev.kizuna.meridian.humanoid.server.HumanoidTier;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.EnumSet;
import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.Vec3;

/** 蛇：盘好了才弹得出去、咬中了会中毒、连着咬毒就少、惹了它先盘起来、打哪儿伤哪儿。 */
public final class SnakeGameTest {
    private static final BlockPos SPOT = new BlockPos(3, 2, 3);
    private static final int SETTLE = 10;

    @GameTest(maxTicks = 100)
    public void strikesOnlyFromACoilAndPoisons(GameTestHelper test) {
        Snake snake = born(test);
        snake.removeFreeWill();
        Mob prey = prey(test, snake, EntityTypes.PIG);
        test.runAfterDelay(SETTLE, () -> {
            test.assertFalse(snake.strikeAt(prey), "没盘就弹出去了");
            test.assertTrue(snake.coiled(), "没盘起来");
        });
        test.onEachTick(() -> {
            if (snake.tickCount > SETTLE && !prey.hasEffect(MobEffects.POISON)) {
                snake.strikeAt(prey);
            }
        });
        test.succeedWhen(() -> test.assertTrue(prey.hasEffect(MobEffects.POISON), "咬了没中毒：" + snake.act() + " "
                + Ground.refusal(snake, prey, "meridian_wild_beasts:viper_strike")));
    }

    @GameTest(maxTicks = 200)
    public void aSecondBiteCarriesLessVenom(GameTestHelper test) {
        Snake snake = born(test);
        snake.removeFreeWill();
        Mob prey = prey(test, snake, EntityTypes.PIG);
        int[] first = new int[1];
        test.onEachTick(() -> {
            if (snake.tickCount <= SETTLE) {
                return;
            }
            var poison = prey.getEffect(MobEffects.POISON);
            if (poison == null) {
                snake.strikeAt(prey);
            } else if (first[0] == 0) {
                first[0] = poison.getDuration();
                prey.removeEffect(MobEffects.POISON);
            }
        });
        test.succeedWhen(() -> {
            var poison = prey.getEffect(MobEffects.POISON);
            test.assertTrue(first[0] > 0 && poison != null, "还没咬第二口");
            test.assertTrue(poison.getDuration() < first[0] * 0.7, "第二口的毒没少：" + first[0] + " " + poison.getDuration());
        });
    }

    @GameTest(maxTicks = 100)
    public void coilsUpWhenProvoked(GameTestHelper test) {
        Snake snake = born(test);
        Mob foe = prey(test, snake, EntityTypes.PIG);
        test.runAfterDelay(SETTLE, () -> snake.setLastHurtByMob(foe));
        test.succeedWhen(() -> test.assertTrue(snake.coiled() && snake.isAggressive(), "惹了它没盘起来"));
    }

    @GameTest
    public void aimedPartFollowsTheCurvedBody(GameTestHelper test) {
        Snake snake = born(test);
        snake.setNoAi(true);
        snake.snapTo(snake.position(), 0, 0);
        snake.setYBodyRot(0);
        snake.setYHeadRot(0);
        for (String id : new String[] {"head/head", "front/s05", "middle/s08", "rear/s13"}) {
            aim(test, snake, id, new Vec(0, 1, 0), id.substring(0, id.indexOf('/')));
        }
        snake.coil(true);
        aim(test, snake, "head/head", new Vec(0, 1, 0), "head");
        snake.discard();
        test.succeed();
    }

    /** 不会动的猎物，摆在蛇跟前够得着的地方。 */
    private static Mob prey(GameTestHelper test, Snake snake, EntityType<? extends Mob> type) {
        Mob prey = type.create(test.getLevel(), EntitySpawnReason.COMMAND);
        prey.setNoAi(true);
        prey.snapTo(snake.position().add(0, 0, 1.2), 180, 0);
        test.getLevel().addFreshEntity(prey);
        return prey;
    }

    /** 从 from 那边对着这个箱子此刻的中心打，伤的该是 part。 */
    private static void aim(GameTestHelper test, Snake snake, String id, Vec from, String part) {
        PartBox box = snake.partHitboxes().boxes().stream().filter(each -> each.id().equals(id)).findFirst()
                .orElseThrow();
        Vec at = snake.partPose().of(id).apply(box.center());
        Vec3 target = snake.position().add(at.x(), at.y(), at.z());
        var player = test.makeMockServerPlayerInLevel();
        Vec3 eye = target.add(from.x() * 2, from.y() * 2, from.z() * 2);
        player.setPos(eye.subtract(0, player.getEyeHeight(), 0));
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, target);
        ProjectileUtil.getHitResultOnViewVector(player, entity -> entity == snake, 3);
        var struck = VanillaDamageFabric.aimedPart(snake, test.getLevel().damageSources().playerAttack(player));
        player.discard();
        test.assertTrue(struck.equals(Optional.of(part)), "对着 " + id + " 打到了 " + struck);
    }

    /** 玄蛇咬人靠力气，不下毒；绕到它身后的吃一尾巴。 */
    @GameTest(maxTicks = 200)
    public void giantSnakeBitesAheadAndSweepsBehind(GameTestHelper test) {
        Snake snake = born(test, "dark_serpent");
        snake.removeFreeWill();
        Mob prey = prey(test, snake, EntityTypes.PIG);
        prey.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        prey.setHealth(200);
        var seen = EnumSet.noneOf(BeastAct.class);
        float[] afterBite = new float[1];
        test.onEachTick(() -> {
            if (snake.tickCount <= SETTLE) {
                return;
            }
            snake.strikeAt(prey);
            if (snake.act().strike()) {
                seen.add(snake.act());
            }
            if (!snake.busy() && prey.getHealth() < 200 && afterBite[0] == 0) {
                test.assertTrue(seen.equals(EnumSet.of(BeastAct.STRIKE)), "前头的没用咬：" + seen);
                afterBite[0] = prey.getHealth();
                prey.snapTo(snake.position().add(0, 0, -1.2), 0, 0);
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(seen.contains(BeastAct.TAIL) && prey.getHealth() < afterBite[0],
                    "没扫到身后的：" + seen + " " + prey.getHealth() + " " + Ground.refusal(snake, prey,
                            "meridian_wild_beasts:dark_serpent_" + (afterBite[0] == 0 ? "strike" : "tail")));
            test.assertFalse(prey.hasEffect(MobEffects.POISON), "玄蛇不该有毒");
        });
    }

    private static Snake born(GameTestHelper test) {
        return born(test, "viper");
    }

    private static Snake born(GameTestHelper test, String kind) {
        var species = BeastSpecies.of("meridian_wild_beasts:" + kind).orElseThrow();
        Ground.lay(test);
        LivingEntity beast = WildBeastEntities.type(species).create(test.getLevel(), EntitySpawnReason.COMMAND);
        beast.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SPOT)), 0, 0);
        HumanoidSpeciesBirths.birth(beast, HumanoidTier.MORTAL);
        test.getLevel().addFreshEntity(beast);
        return (Snake) beast;
    }
}
