package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.vanilla.fabric.DamageEquipmentOverrides;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric.DamageProvider;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric.LocalArmor;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric.WeaponDamageCap;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

/** 战马甲护头、颈、胸、臀；四条腿和尾巴露在外头。 */
final class BardingArmor implements DamageEquipmentOverrides.Provider {
    /** 和原版铁马铠一样厚。 */
    static final double ARMOR = 5;
    private static final Set<String> COVERED = Set.of("head", "neck", "chest", "rump");

    @Override
    public Optional<LocalArmor> armor(LivingEntity target, String part, Optional<EquipmentSlot> slot) {
        return target instanceof Steed steed && Tack.BARDING.on(steed.tack()) && COVERED.contains(part)
                ? Optional.of(new LocalArmor(ARMOR, 0)) : Optional.empty();
    }

    @Override
    public Optional<WeaponDamageCap> weapon(DamageProvider source) {
        return Optional.empty();
    }
}
