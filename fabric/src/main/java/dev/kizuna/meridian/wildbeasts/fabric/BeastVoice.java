package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.Map;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** 各种独行兽平时、出招、挨打、死去用原版哪个声音、多高。 */
record BeastVoice(SoundEvent ambient, SoundEvent strike, SoundEvent hurt, SoundEvent death, float pitch) {
    private static final BeastVoice BEAR = new BeastVoice(SoundEvents.POLAR_BEAR_AMBIENT, SoundEvents.POLAR_BEAR_WARNING,
            SoundEvents.POLAR_BEAR_HURT, SoundEvents.POLAR_BEAR_DEATH, 0.8F);
    private static final Map<String, BeastVoice> ALL = Map.of(
            "bear", BEAR,
            "tiger", new BeastVoice(SoundEvents.RAVAGER_AMBIENT, SoundEvents.RAVAGER_ATTACK,
                    SoundEvents.RAVAGER_HURT, SoundEvents.RAVAGER_DEATH, 1.4F),
            "white_brow_tiger", new BeastVoice(SoundEvents.RAVAGER_AMBIENT, SoundEvents.RAVAGER_ATTACK,
                    SoundEvents.RAVAGER_HURT, SoundEvents.RAVAGER_DEATH, 1.05F),
            "leopard", new BeastVoice(SoundEvents.OCELOT_AMBIENT, SoundEvents.FOX_AGGRO,
                    SoundEvents.OCELOT_HURT, SoundEvents.OCELOT_DEATH, 0.55F),
            "dhole", new BeastVoice(SoundEvents.FOX_AMBIENT, SoundEvents.FOX_BITE,
                    SoundEvents.FOX_HURT, SoundEvents.FOX_DEATH, 0.8F),
            "horse", new BeastVoice(SoundEvents.HORSE_AMBIENT, SoundEvents.HORSE_ANGRY,
                    SoundEvents.HORSE_HURT, SoundEvents.HORSE_DEATH, 1),
            "donkey", new BeastVoice(SoundEvents.DONKEY_AMBIENT, SoundEvents.DONKEY_ANGRY,
                    SoundEvents.DONKEY_HURT, SoundEvents.DONKEY_DEATH, 1));

    static BeastVoice of(BeastSpecies species) {
        return ALL.getOrDefault(species.kin(), BEAR);
    }
}
