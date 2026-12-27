package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import java.util.Map;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** 各种鸟叫起来用原版哪个声音、多高。 */
record BirdVoice(SoundEvent call, float pitch) {
    private static final BirdVoice EAGLE = new BirdVoice(SoundEvents.FOX_SCREECH, 1.6F);
    private static final Map<String, BirdVoice> ALL = Map.of(
            "eagle", EAGLE,
            "golden_eagle", new BirdVoice(SoundEvents.FOX_SCREECH, 1.1F),
            "red_crowned_crane", new BirdVoice(SoundEvents.GOAT_SCREAMING_AMBIENT, 1.7F),
            "egret", new BirdVoice(SoundEvents.FROG_AMBIENT, 0.6F),
            "cormorant", new BirdVoice(SoundEvents.STRIDER_AMBIENT, 0.8F),
            "golden_pheasant", new BirdVoice(SoundEvents.PARROT_AMBIENT, 0.7F));

    static BirdVoice of(BeastSpecies species) {
        return ALL.getOrDefault(species.id(), EAGLE);
    }
}
