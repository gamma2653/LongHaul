package net.longhaul.raider;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.longhaul.raider.RaiderCamps.Camp;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** {@code /longhaul raiders place [size]} and {@code /longhaul raiders remove}, for operators. */
final class RaiderCommand {
    private static final int NEAR = 64;

    private RaiderCommand() {
    }

    static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> dispatcher.register(Commands.literal("longhaul")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("raiders")
                        .then(Commands.literal("place").executes(c -> place(c.getSource(), 0))
                                .then(Commands.argument("size", IntegerArgument.integer(1, 12))
                                        .executes(c -> place(c.getSource(), IntegerArgument.getInteger(c, "size")))))
                        .then(Commands.literal("remove").executes(c -> remove(c.getSource()))))));
    }

    private static int place(CommandSourceStack source, int size) {
        Camp camp = source.getLevel().dimension() == Level.OVERWORLD ? RaiderSystem.place(source.getLevel(), BlockPos.containing(source.getPosition()), size) : null;
        if (camp == null) {
            source.sendFailure(Component.translatable("message.longhaul.raiders_not_here"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.longhaul.raiders_placed", camp.size, camp.pos().toShortString()), true);
        return camp.size;
    }

    private static int remove(CommandSourceStack source) {
        Camp camp = source.getLevel().dimension() == Level.OVERWORLD
                ? RaiderCamps.get(source.getServer()).nearest(BlockPos.containing(source.getPosition()), NEAR) : null;
        if (camp == null) {
            source.sendFailure(Component.translatable("message.longhaul.no_raiders"));
            return 0;
        }
        RaiderSystem.remove(source.getLevel(), camp);
        source.sendSuccess(() -> Component.translatable("message.longhaul.raiders_removed", camp.pos().toShortString()), true);
        return 1;
    }
}
