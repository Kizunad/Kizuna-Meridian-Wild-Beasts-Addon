package dev.kizuna.meridian.wildbeasts.server;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.kizuna.meridian.human.server.HumanBirth;
import dev.kizuna.meridian.protocol.BodyProtobuf;
import dev.kizuna.meridian.protocol.pb.BodyMessages.*;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import java.util.SplittableRandom;
import org.junit.Test;

public class BeastBodyTest {
    private static final TimeCursor NOW = TimeCursor.newBuilder().setDomain("test:clock").setEpoch("e")
            .setElapsedMillis(1000).build();
    private static final BeastSpecies WOLF = BeastSpecies.MOUNTAIN_WOLF;
    private static final BodyTemplate TEMPLATE = WildBeastContent.template(WOLF);

    /** 有专用外形的，境界越高个头越大；三档同一份外形的不放大。 */
    @Test
    public void ranksWithTheirOwnLooksAreBigger() {
        for (var species : BeastSpecies.values()) {
            boolean own = species.models().stream().distinct().count() == 3;
            assertEquals(species.id(), own ? 1.1 : 1, species.shape().size(BeastRank.WANDERING), 1e-9);
            assertEquals(species.id(), own ? 1.2 : 1, species.shape().size(BeastRank.TRUE), 1e-9);
        }
    }

    @Test
    public void everyRankIsAValidBodyWithItsOwnChannelsAndAge() {
        for (var rank : BeastRank.values()) {
            var years = WOLF.years(rank);
            for (long seed = 0; seed < 100; seed++) {
                var body = born(rank, seed);
                BodyProtobuf.fromMessage(body);
                assertEquals(9, body.getStructure().getPartsCount());
                assertEquals(body.getStructure().getPartsList().stream().map(PartDefinition::getId)
                        .sorted().toList(), WOLF.build().hitboxes().boxes().stream().map(PartBox::part).sorted().toList());
                assertEquals(8, body.getStructure().getMeridiansCount());
                long open = body.getMeridianStatesList().stream()
                        .filter(state -> state.getOpening().getStage() == MeridianOpeningStage.OPENED).count();
                switch (rank) {
                    case UNOPENED -> assertEquals(0, open);
                    case WANDERING -> assertTrue(open >= 1 && open <= 6);
                    case TRUE -> assertEquals(8, open);
                }
                double age = body.getVitality().getAgeSeconds() / HumanBirth.SECONDS_PER_YEAR;
                assertTrue(rank + " " + age, age >= years.low() && age <= years.high());
                assertTrue(body.getVitality().getLifespanLimitSeconds() > body.getVitality().getAgeSeconds());
            }
        }
    }

    /** 每种兽会的招、受击和倒下都有轨迹；白额虎王用虎的剪辑，轨迹是按自己的骨架另算的。 */
    @Test
    public void everyMoveHasTheClipItPlays() {
        for (var species : BeastSpecies.values()) {
            species.moves().forEach(move -> assertTrue(species.id() + " 缺 " + move.act(),
                    species.tracks().has(species.clip(move.act()))));
            for (String act : new String[] {"hurt_l", "hurt_r", "death"}) {
                assertTrue(species.id() + " 缺 " + act, species.tracks().has(species.clip(act)));
            }
            if (species.build() instanceof QuadrupedBuild) {
                String idle = species.grazes() ? "graze" : "sniff";
                assertTrue(species.id() + " 缺 " + idle, species.tracks().has(species.clip(idle)));
            }
            if (species.build() instanceof AvianBuild bird) {
                double liftOff = bird.flight().liftOffTicks() / 20.0;
                assertTrue(species.id(), liftOff > 0 && liftOff < species.tracks().seconds(species.clip("takeoff")));
            }
        }
        assertEquals("tiger_pounce", BeastSpecies.of("meridian_wild_beasts:white_brow_tiger").orElseThrow().clip("pounce"));
        for (var species : BeastSpecies.values()) {
            species.own().forEach(act -> assertEquals(species.id() + "_" + act, species.clip(act)));
        }
    }

    /** 身体里的肌肉必须正好是「底子 × 练过的年数和天资」，档位不在公式里。用同一个种子重抽一遍来历来对。 */
    @Test
    public void muscleComesOnlyFromTrainedYearsAndTalent() {
        double base = ((QuadrupedBuild) WOLF.build()).hindleg().strength();
        for (var rank : BeastRank.values()) {
            for (long seed = 0; seed < 100; seed++) {
                var life = BeastGrowth.roll(WOLF.years(rank), new SplittableRandom(seed));
                assertTrue(life.trainedYears() < life.ageYears());
                assertEquals(base * BeastGrowth.factor(life.trainedYears(), life.talent()),
                        strength(born(rank, seed)), 1e-6);
            }
        }
    }

    /** 不同档的年岁抽样范围换成同一个，长出来的肌肉就逐只相同。 */
    @Test
    public void sameYearsGiveTheSameMuscleWhateverTheRank() {
        var same = new BeastSpecies.Years(12, 12);
        for (long seed = 0; seed < 100; seed++) {
            var first = BeastGrowth.roll(same, new SplittableRandom(seed));
            var second = BeastGrowth.roll(same, new SplittableRandom(seed));
            assertEquals(first.muscleFactor(), second.muscleFactor(), 0);
        }
        assertTrue(BeastGrowth.factor(12, 1) > BeastGrowth.factor(3, 1));
        assertTrue(BeastGrowth.factor(200, 1) <= 1 + BeastGrowth.MAXIMUM_GAIN);
    }

    @Test
    public void olderRanksAreStrongerOnAverageButWeakOldOnesExist() {
        double mortal = average(BeastRank.UNOPENED);
        double wandering = average(BeastRank.WANDERING);
        double trueQi = average(BeastRank.TRUE);
        assertTrue(mortal < wandering && wandering < trueQi);
        boolean weakVeteran = false;
        for (long seed = 0; seed < 500; seed++) {
            weakVeteran |= strength(born(BeastRank.WANDERING, seed)) < mortal;
        }
        assertTrue("没有一只境界高而体弱的", weakVeteran);
    }

    /** 玄蛇最老能到四百八十岁：哪一种、哪一档，生下来都还没到寿限。 */
    @Test
    public void nobodyIsBornPastItsLifespan() {
        for (var species : BeastSpecies.values()) {
            for (var rank : BeastRank.values()) {
                assertTrue(species.id() + " " + rank, BeastBody.lifespanYears(species) > species.years(rank).high());
            }
        }
    }

    /** 开了的脉带着真元出生，真炁档够嚎一声；没开的只有一份自然真元。 */
    @Test
    public void openedChannelsAreBornWithQi() {
        for (long seed = 0; seed < 100; seed++) {
            for (var rank : BeastRank.values()) {
                for (var channel : born(rank, seed).getMeridianStatesList()) {
                    double qi = channel.getLumenQi().getEntries(0).getAmount();
                    boolean opened = channel.getOpening().getStage() == MeridianOpeningStage.OPENED;
                    assertTrue(rank + " " + channel.getId() + " " + qi,
                            opened ? qi > (rank == BeastRank.TRUE ? 4 : 1) : qi == HumanBirth.INITIAL_QI_PER_MERIDIAN);
                }
            }
        }
    }

    @Test
    public void brainHeartOrLowTotalHpIsLethal() {
        var body = born(BeastRank.WANDERING, 1);
        assertFalse(BeastBody.lethal(body));
        for (String organ : new String[] {"brain", "heart", "ears"}) {
            var wounded = body.toBuilder();
            wounded.getOrganStatesBuilderList().stream().filter(state -> state.getId().equals(organ))
                    .forEach(state -> state.setHp(0));
            assertEquals(organ, !organ.equals("ears"), BeastBody.lethal(wounded.build()));
        }
        var drained = body.toBuilder();
        drained.getPartStatesBuilderList().forEach(part -> part.setHp(part.getHp() * 0.19));
        assertTrue(BeastBody.lethal(drained.build()));
    }

    private static BodySnapshot born(BeastRank rank, long seed) {
        return BeastBody.born(TEMPLATE, WOLF, "meridian_humanoid:entity/x", NOW, rank,
                new SplittableRandom(seed));
    }

    private static double strength(BodySnapshot body) {
        return body.getStructure().getTissuesList().stream()
                .filter(tissue -> tissue.getId().equals("hind_left_leg_muscle")).findFirst().orElseThrow()
                .getCapacity().getStrengthNewtons();
    }

    private static double average(BeastRank rank) {
        double sum = 0;
        for (long seed = 0; seed < 500; seed++) {
            sum += strength(born(rank, seed));
        }
        return sum / 500;
    }
}
