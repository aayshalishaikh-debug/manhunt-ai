package com.manhuntai.command;

import com.manhuntai.config.ConfigManager;
import com.manhuntai.config.ManhuntConfig;
import com.manhuntai.game.ManhuntManager;
import com.manhuntai.network.ManhuntNetworking;
import com.manhuntai.util.ManhuntPermissions;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.Locale;

public final class ManhuntCommand {
    private ManhuntCommand() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("manhunt")
                .requires(src -> ManhuntPermissions.isOperator(src.getPermissions()))
                .executes(ctx -> {
                    ServerPlayerEntity player = ctx.getSource().getPlayerOrThrow();
                    ManhuntNetworking.sendOpenGui(player);
                    return 1;
                })
                .then(CommandManager.literal("start").executes(ctx -> {
                    ServerPlayerEntity initiator = ctx.getSource().getPlayer();
                    ManhuntManager.getInstance().start(ctx.getSource().getServer(), initiator);
                    return 1;
                }))
                .then(CommandManager.literal("stop").executes(ctx -> {
                    ManhuntManager.getInstance().stop(ctx.getSource().getServer(), true);
                    return 1;
                }))
                .then(CommandManager.literal("status").executes(ctx -> {
                    ctx.getSource().sendFeedback(() -> Text.literal(ManhuntManager.getInstance().getStatusSummary()), false);
                    return 1;
                }))
                .then(CommandManager.literal("reload").executes(ctx -> {
                    ConfigManager.load();
                    ctx.getSource().sendFeedback(() -> Text.literal("Reloaded config/manhunt-ai.json."), true);
                    return 1;
                }))
                .then(CommandManager.literal("hunters")
                        .then(CommandManager.argument("count", IntegerArgumentType.integer(0, 20))
                                .executes(ctx -> {
                                    int count = IntegerArgumentType.getInteger(ctx, "count");
                                    ManhuntConfig cfg = ConfigManager.get();
                                    cfg.hunters.count = count;
                                    ConfigManager.set(cfg);
                                    ctx.getSource().sendFeedback(() -> Text.literal("AI Hunter count set to " + cfg.hunters.count), true);
                                    return 1;
                                })))
                .then(CommandManager.literal("difficulty")
                        .then(CommandManager.argument("level", StringArgumentType.word())
                                .executes(ctx -> {
                                    String raw = StringArgumentType.getString(ctx, "level").toUpperCase(Locale.ROOT);
                                    try {
                                        ManhuntConfig.HunterDifficulty diff = ManhuntConfig.HunterDifficulty.valueOf(raw);
                                        ManhuntConfig cfg = ConfigManager.get();
                                        cfg.hunters.difficulty = diff;
                                        ConfigManager.set(cfg);
                                        ctx.getSource().sendFeedback(() -> Text.literal("Hunter difficulty set to " + diff), true);
                                        return 1;
                                    } catch (IllegalArgumentException e) {
                                        ctx.getSource().sendError(Text.literal("Invalid difficulty: " + raw));
                                        return 0;
                                    }
                                })))
                .then(CommandManager.literal("mode")
                        .then(CommandManager.argument("type", StringArgumentType.word())
                                .executes(ctx -> {
                                    String raw = StringArgumentType.getString(ctx, "type").toUpperCase(Locale.ROOT);
                                    try {
                                        ManhuntConfig.GameMode mode = ManhuntConfig.GameMode.valueOf(raw);
                                        ManhuntConfig cfg = ConfigManager.get();
                                        cfg.gameMode = mode;
                                        ConfigManager.set(cfg);
                                        ctx.getSource().sendFeedback(() -> Text.literal("Game mode set to " + mode), true);
                                        return 1;
                                    } catch (IllegalArgumentException e) {
                                        ctx.getSource().sendError(Text.literal("Valid modes: classic_manhunt, i_am_the_hunter"));
                                        return 0;
                                    }
                                })))
        );
    }
}
