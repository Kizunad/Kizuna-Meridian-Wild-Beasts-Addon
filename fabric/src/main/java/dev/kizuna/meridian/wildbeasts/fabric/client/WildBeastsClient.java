package dev.kizuna.meridian.wildbeasts.fabric.client;

import dev.kizuna.meridian.wildbeasts.fabric.WildBeastEntities;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

/** 客户端：野兽的渲染器、几何登记和走跑。 */
public final class WildBeastsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var animations = new BeastAnimations();
        WildBeastEntities.types().forEach((species, type) ->
                EntityRendererRegistry.register(type, context -> new BeastRenderer(context, species)));
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath(WildBeastContent.NAMESPACE, "beast_geometry"), animations);
        ClientTickEvents.END_CLIENT_TICK.register(animations::tick);
    }
}
