package dev.kizuna.meridian.wildbeasts.server;

import static dev.kizuna.meridian.core.BodySnapshot.CURRENT_SCHEMA_VERSION;

import dev.kizuna.meridian.human.server.HumanBirth;
import dev.kizuna.meridian.human.server.HumanOpening;
import dev.kizuna.meridian.protocol.QiDensity;
import dev.kizuna.meridian.protocol.pb.BodyMessages.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/** 野兽的出生和致死，各族共用。 */
public final class BeastBody {
    /** 致死：脑或心归零，或全身部位 HP 低于两成。 */
    private static final Set<String> VITAL_ORGANS = Set.of(QuadrupedAnatomy.BRAIN, QuadrupedAnatomy.HEART);
    private static final double DEATH_HP_RATIO = 0.2;
    /** 寿限至少这么多年；活得长的按最老那档的年岁上限再留四分之一，生下来不会已经到头。 */
    private static final double LEAST_LIFESPAN_YEARS = 60;
    private static final double LIFESPAN_MARGIN = 1.25;
    /** 开了的脉生下来装几成真元，和类人一样分两档抽；没开的只有一份自然真元。 */
    private static final double WANDERING_FILL_LOW = 0.1;
    private static final double WANDERING_FILL_HIGH = 0.6;
    private static final double TRUE_FILL_LOW = 0.4;
    private static final double TRUE_FILL_HIGH = 0.9;
    private static final String NONE = "meridian:none";
    private static final MeridianOpening OPEN = MeridianOpening.newBuilder()
            .setStage(MeridianOpeningStage.OPENED).setProgress(1).build();
    private static final MeridianOpening CLOSED = MeridianOpening.newBuilder()
            .setStage(MeridianOpeningStage.UNOPENED).setProgress(0).build();

    private BeastBody() { }

    public static boolean lethal(BodySnapshot wounded) {
        // 宿主已扣除本击伤量。
        boolean organDead = wounded.getOrganStatesList().stream()
                .anyMatch(organ -> VITAL_ORGANS.contains(organ.getId()) && organ.getHp() <= 0);
        if (organDead) {
            return true;
        }
        double hp = wounded.getPartStatesList().stream().mapToDouble(PartState::getHp).sum();
        double maximum = wounded.getStructure().getPartsList().stream().mapToDouble(PartDefinition::getMaxHp).sum();
        return hp < maximum * DEATH_HP_RATIO;
    }

    /** 哪几条脉开：游炁档随机开几条游炁层，真炁档两层全开。 */
    public static Set<String> opened(BeastBuild build, BeastRank rank, RandomGenerator random) {
        var result = new HashSet<String>();
        switch (rank) {
            case UNOPENED -> { }
            case WANDERING -> result.addAll(pick(build.wanderingChannels(),
                    1 + random.nextInt(build.wanderingChannels().size()), random));
            case TRUE -> {
                result.addAll(build.wanderingChannels());
                result.addAll(build.trueChannels());
            }
        }
        return result;
    }

    public static BodySnapshot born(BodyTemplate template, BeastSpecies species, String bodyId, TimeCursor now,
                                    BeastRank rank, RandomGenerator random) {
        var life = BeastGrowth.roll(species.years(rank), random);
        var open = opened(species.build(), rank, random);
        var structure = template.getStructure().toBuilder();
        for (var channel : structure.getMeridiansBuilderList()) {
            if (open.contains(channel.getId())) {
                channel.setLumenVolume(channel.getLumenVolume() + HumanOpening.LUMEN_VOLUME_GAIN);
            }
        }
        double muscle = life.muscleFactor();
        for (var tissue : structure.getTissuesBuilderList()) {
            var capacity = tissue.getCapacityBuilder();
            capacity.setStrengthNewtons(capacity.getStrengthNewtons() * muscle)
                    .setBurstWatts(capacity.getBurstWatts() * muscle)
                    .setEnduranceJoules(capacity.getEnduranceJoules() * muscle);
        }
        var vitality = VitalityState.newBuilder()
                .setAgeSeconds(life.ageYears() * HumanBirth.SECONDS_PER_YEAR)
                .setDead(false)
                .setSpentLifespanSeconds(0)
                .setLifespanLimitSeconds(lifespanYears(species) * HumanBirth.SECONDS_PER_YEAR)
                .build();
        var body = BodySnapshot.newBuilder()
                .setSchemaVersion(CURRENT_SCHEMA_VERSION)
                .setRevision(0)
                .setId(bodyId)
                .setTemplate(template.getReference())
                .setStructure(structure)
                .setRealm(rank == BeastRank.TRUE ? Realm.TRUE_QI : Realm.WANDERING_QI)
                .setSettledAt(now)
                .setVitality(vitality);
        for (var part : structure.getPartsList()) {
            body.addPartStatesBuilder().setId(part.getId()).setHp(part.getMaxHp());
        }
        for (var tissue : structure.getTissuesList()) {
            body.addTissueStatesBuilder().setId(tissue.getId()).setHp(tissue.getMaxHp()).setFatigue(0);
        }
        for (var organ : structure.getOrgansList()) {
            body.addOrganStatesBuilder().setId(organ.getId()).setHp(organ.getMaxHp())
                    .setBuffer(QiInventory.getDefaultInstance());
        }
        // 脉里的元由类人宿主记成欠区域的账，之后逐笔还。
        for (var meridian : structure.getMeridiansList()) {
            boolean opened = open.contains(meridian.getId());
            double amount = opened ? meridian.getLumenVolume() * QiDensity.FREE * fill(rank, random)
                    : HumanBirth.INITIAL_QI_PER_MERIDIAN;
            body.addMeridianStatesBuilder()
                    .setId(meridian.getId())
                    .setFatigue(0)
                    .setCondition(MeridianCondition.INTACT)
                    .setOpening(opened ? OPEN : CLOSED)
                    .setLumenQi(QiInventory.newBuilder().addEntries(Qi.newBuilder().setAttribute(NONE)
                            .setDensity(QiDensity.FREE).setAmount(amount)))
                    .setWallQi(QiInventory.getDefaultInstance());
        }
        return body.build();
    }

    static double lifespanYears(BeastSpecies species) {
        return Math.max(LEAST_LIFESPAN_YEARS, species.years(BeastRank.TRUE).high() * LIFESPAN_MARGIN);
    }

    private static double fill(BeastRank rank, RandomGenerator random) {
        double low = rank == BeastRank.TRUE ? TRUE_FILL_LOW : WANDERING_FILL_LOW;
        double high = rank == BeastRank.TRUE ? TRUE_FILL_HIGH : WANDERING_FILL_HIGH;
        return low + (high - low) * random.nextDouble();
    }

    private static List<String> pick(List<String> from, int count, RandomGenerator random) {
        var pool = new ArrayList<>(from);
        var chosen = new ArrayList<String>();
        for (int i = 0; i < count; i++) {
            chosen.add(pool.remove(random.nextInt(pool.size())));
        }
        return chosen;
    }
}
