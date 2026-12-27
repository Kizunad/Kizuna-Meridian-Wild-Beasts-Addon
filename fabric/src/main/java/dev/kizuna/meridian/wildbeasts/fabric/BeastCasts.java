package dev.kizuna.meridian.wildbeasts.fabric;

import dev.kizuna.meridian.technique.fabric.TechniqueFabric;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.CastOutcome;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.CastRequest;
import dev.kizuna.meridian.technique.protocol.pb.TechniqueMessages.TechniqueReference;
import dev.kizuna.meridian.technique.server.TechniqueService;
import dev.kizuna.meridian.vanilla.fabric.VanillaDamageFabric;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.world.entity.LivingEntity;

/** 替野兽向功法库起手，和看它手上正放着哪一招。 */
final class BeastCasts {
    /** 正在放的一招：哪一式、哪一次。 */
    record Running(String technique, String castId) { }

    private BeastCasts() { }

    static Set<String> known(LivingEntity beast) {
        return TechniqueFabric.running() ? TechniqueFabric.service().known(beast.getUUID()).stream()
                .map(entry -> entry.technique().getId()).collect(Collectors.toSet()) : Set.of();
    }

    static Optional<Running> running(LivingEntity beast) {
        if (!TechniqueFabric.running()) {
            return Optional.empty();
        }
        return TechniqueFabric.service().observe(beast.getUUID()).flatMap(TechniqueService.Observation::cast)
                .map(cast -> cast.active().getRequest())
                .map(request -> new Running(request.getTechnique().getId(), request.getCastId()));
    }

    /** 按先后试，功法库收下哪一招就是哪一招。 */
    static Optional<String> tryCast(LivingEntity beast, LivingEntity target, Collection<String> candidates) {
        for (String technique : candidates) {
            ask(beast, target, technique);
            if (running(beast).isPresent()) {
                return Optional.of(technique);
            }
        }
        return Optional.empty();
    }

    /** 向功法库起一次手，给回执；没有身体、没有这一式时是空。 */
    static Optional<CastOutcome> ask(LivingEntity beast, LivingEntity target, String technique) {
        var body = VanillaDamageFabric.inspectBody(beast).orElse(null);
        if (body == null || !TechniqueFabric.running()) {
            return Optional.empty();
        }
        var service = TechniqueFabric.service();
        return service.registry().findLatest(technique).map(definition -> service.cast(beast.getUUID(),
                CastRequest.newBuilder().setBodyId(body.getId())
                        .setTechnique(TechniqueReference.newBuilder().setId(definition.getId())
                                .setVersion(definition.getVersion()))
                        .setTargetId(target.getStringUUID()).setCastId(UUID.randomUUID().toString()).build()));
    }
}
