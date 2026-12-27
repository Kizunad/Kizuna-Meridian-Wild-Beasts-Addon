package dev.kizuna.meridian.wildbeasts.server;

import java.util.random.RandomGenerator;

/**
 * 野兽的身体按「活了几年、练了几年、天资如何」长。境界高的更壮，只因为它活得久、练得久；这里的公式不看境界，
 * 同样练过 12 年、同样天资的两只，肌肉一样。数值全是占位。
 */
public final class BeastGrowth {
    /** 练到头最多比没练过的多六成。 */
    static final double MAXIMUM_GAIN = 0.6;
    /** 前快后慢：约 8 年走完六成多。 */
    static final double GAIN_YEARS = 8;
    static final double TALENT_SPREAD = 0.15;
    private static final double TRAINED_SHARE_LOW = 0.4;
    private static final double TRAINED_SHARE_HIGH = 0.9;

    /** 一只兽的来历。 */
    public record Life(double ageYears, double trainedYears, double talent) {
        public double muscleFactor() {
            return BeastGrowth.factor(trainedYears, talent);
        }
    }

    private BeastGrowth() { }

    public static double factor(double trainedYears, double talent) {
        return (1 + MAXIMUM_GAIN * (1 - Math.exp(-trainedYears / GAIN_YEARS))) * talent;
    }

    /** 抽来历：先抽年岁，再抽其中有几年在练，最后抽天资。 */
    public static Life roll(BeastSpecies.Years years, RandomGenerator random) {
        double age = between(years.low(), years.high(), random);
        double trained = age * between(TRAINED_SHARE_LOW, TRAINED_SHARE_HIGH, random);
        // 两次均匀抽样取平均，多数个体靠近中等天资。
        double talent = 1 + TALENT_SPREAD * (random.nextDouble() + random.nextDouble() - 1);
        return new Life(age, trained, talent);
    }

    private static double between(double low, double high, RandomGenerator random) {
        return low + (high - low) * random.nextDouble();
    }
}
