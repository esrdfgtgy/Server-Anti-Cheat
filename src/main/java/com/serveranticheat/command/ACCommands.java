
package com.serveranticheat.command;

import com.serveranticheat.ServerAntiCheat;
import com.serveranticheat.data.PlayerRecord;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;

import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ACCommands {

    private static final SimpleCommandExceptionType PLAYER_NOT_FOUND =
            new SimpleCommandExceptionType(
                    Component.literal("بازیکن پیدا نشد.")
            );

    private static final SimpleCommandExceptionType INVALID_TIME =
            new SimpleCommandExceptionType(
                    Component.literal(
                            "زمان نامعتبر است. مثال: 30m یا 2h یا 1d یا perm"
                    )
            );

    private ACCommands() {
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher
    ) {

        LiteralArgumentBuilder<CommandSourceStack> root =
                Commands.literal("sac")
                        .requires(source -> source.hasPermission(2));

        // STATUS COMMAND
        root.then(
                Commands.literal("status")
                        .then(
                                Commands.argument(
                                        "player",
                                        GameProfileArgument.gameProfile()
                                ).executes(context -> {

                                    NameAndId player = one(
                                            GameProfileArgument.getGameProfiles(
                                                    context,
                                                    "player"
                                            )
                                    );

                                    PlayerRecord record =
                                            ServerAntiCheat.DATA.find(
                                                    player.id()
                                            );

                                    if (record == null) {
                                        context.getSource().sendSuccess(
                                                () -> Component.literal(
                                                        "برای این بازیکن سابقه‌ای ثبت نشده است."
                                                ),
                                                false
                                        );

                                        return 1;
                                    }

                                    String message =
                                            "بازیکن: " + record.lastName
                                            + " | تخلفات: " + record.violations
                                            + " | آخرین دلیل: " + record.lastReason
                                            + " | بن دائمی: " + record.permanentBan
                                            + " | پایان بن: " + record.bannedUntil;

                                    context.getSource().sendSuccess(
                                            () -> Component.literal(message),
                                            false
                                    );

                                    return 1;
                                })
                        )
        );

        // UNBAN COMMAND
        root.then(
                Commands.literal("unban")
                        .then(
                                Commands.argument(
                                        "player",
                                        GameProfileArgument.gameProfile()
                                ).executes(context -> {

                                    NameAndId player = one(
                                            GameProfileArgument.getGameProfiles(
                                                    context,
                                                    "player"
                                            )
                                    );

                                    ServerAntiCheat.DATA.unban(player.id());

                                    context.getSource().sendSuccess(
                                            () -> Component.literal(
                                                    "بن بازیکن لغو شد."
                                            ),
                                            true
                                    );

                                    return 1;
                                })
                        )
        );

        // UNMARK COMMAND (operator permission is required by the /sac root)
        root.then(
                Commands.literal("unmark")
                        .then(Commands.argument("player", GameProfileArgument.gameProfile())
                                .executes(context -> {
                                    NameAndId player = one(GameProfileArgument.getGameProfiles(context, "player"));
                                    ServerAntiCheat.DATA.unmark(player.id());
                                    context.getSource().sendSuccess(() -> Component.literal("نشان CHEATER حذف شد."), true);
                                    return 1;
                                }))
        );

        // RESET COMMAND
        root.then(
                Commands.literal("reset")
                        .then(
                                Commands.argument(
                                        "player",
                                        GameProfileArgument.gameProfile()
                                ).executes(context -> {

                                    NameAndId player = one(
                                            GameProfileArgument.getGameProfiles(
                                                    context,
                                                    "player"
                                            )
                                    );

                                    ServerAntiCheat.DATA.reset(player.id());

                                    context.getSource().sendSuccess(
                                            () -> Component.literal(
                                                    "مرحله و سابقه مجازات بازنشانی شد."
                                            ),
                                            true
                                    );

                                    return 1;
                                })
                        )
        );

        // MANUAL BAN COMMAND
        root.then(
                Commands.literal("ban")
                        .then(
                                Commands.argument(
                                        "player",
                                        GameProfileArgument.gameProfile()
                                )
                                .then(
                                        Commands.argument(
                                                "time",
                                                StringArgumentType.word()
                                        ).executes(context -> {

                                            NameAndId player = one(
                                                    GameProfileArgument.getGameProfiles(
                                                            context,
                                                            "player"
                                                    )
                                            );

                                            String time =
                                                    StringArgumentType.getString(
                                                            context,
                                                            "time"
                                                    );

                                            long duration = parseTime(time);

                                            ServerAntiCheat.DATA.manualBan(
                                                    player.id(),
                                                    player.name(),
                                                    duration
                                            );

                                            context.getSource().sendSuccess(
                                                    () -> Component.literal(
                                                            "محرومیت مدیریتی ثبت شد."
                                                    ),
                                                    true
                                            );

                                            return 1;
                                        })
                                )
                        )
        );

        dispatcher.register(root);
    }

    private static NameAndId one(
            Collection<NameAndId> players
    ) throws CommandSyntaxException {

        if (players.isEmpty()) {
            throw PLAYER_NOT_FOUND.create();
        }

        return players.iterator().next();
    }

    private static long parseTime(
            String value
    ) throws CommandSyntaxException {

        if (value.equalsIgnoreCase("perm")) {
            return -1;
        }

        Matcher matcher = Pattern
                .compile("(\\d+)([smhd])", Pattern.CASE_INSENSITIVE)
                .matcher(value);

        if (!matcher.matches()) {
            throw INVALID_TIME.create();
        }

        long amount;

        try {
            amount = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException exception) {
            throw INVALID_TIME.create();
        }

        if (amount <= 0) {
            throw INVALID_TIME.create();
        }

        return switch (matcher.group(2).toLowerCase()) {
            case "s" -> TimeUnit.SECONDS.toMillis(amount);
            case "m" -> TimeUnit.MINUTES.toMillis(amount);
            case "h" -> TimeUnit.HOURS.toMillis(amount);
            case "d" -> TimeUnit.DAYS.toMillis(amount);
            default -> throw INVALID_TIME.create();
        };
    }
}
