package dev.kizuna.meridian.wildbeasts.fabric;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies;
import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;

/** {@code /wild_beasts tack <坐骑> <鞍具|none>}：给坐骑换鞍具，不用套住、不用物品。 */
final class TackCommand {
    private static final String NONE = "none";

    private TackCommand() { }

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                dispatcher.register(Commands.literal("wild_beasts")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("tack").then(Commands.argument("steeds", EntityArgument.entities())
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((context, builder) ->
                                                SharedSuggestionProvider.suggest(kinds(), builder))
                                        .executes(TackCommand::dress))))));
    }

    private static Stream<String> kinds() {
        return Stream.concat(Stream.of(NONE), BeastSpecies.values().stream()
                .flatMap(species -> species.mount().stream()).flatMap(mount -> mount.tack().stream()).distinct());
    }

    private static int dress(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String kind = StringArgumentType.getString(context, "kind");
        int changed = 0;
        for (var entity : EntityArgument.getEntities(context, "steeds")) {
            if (entity instanceof Steed steed
                    && (kind.equals(NONE) || steed.species().mount().orElseThrow().tack().contains(kind))) {
                steed.dress(kind.equals(NONE) ? List.of() : List.of(kind));
                changed++;
            }
        }
        int count = changed;
        if (count == 0) {
            context.getSource().sendFailure(Component.translatable(
                    "commands." + WildBeastContent.NAMESPACE + ".tack.none"));
        } else {
            context.getSource().sendSuccess(() -> Component.translatable(
                    "commands." + WildBeastContent.NAMESPACE + ".tack.done", count), true);
        }
        return count;
    }
}
