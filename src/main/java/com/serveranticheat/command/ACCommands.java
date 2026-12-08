package com.serveranticheat.command;

import com.serveranticheat.ServerAntiCheat;
import com.serveranticheat.data.PlayerRecord;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.server.players.GameProfileCache;
import com.mojang.authlib.GameProfile;
import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import java.util.UUID;

public final class ACCommands {
    private ACCommands() {}
    public static void register(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("sac").requires(s->s.hasPermission(2))
          .then(Commands.literal("status").then(Commands.argument("player",GameProfileArgument.gameProfile()).executes(c->{GameProfile gp=one(GameProfileArgument.getGameProfiles(c,"player"));PlayerRecord r=ServerAntiCheat.DATA.find(gp.getId());if(r==null){c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("برای این بازیکن سابقه‌ای ثبت نشده است."),false);return 1;}String msg="بازیکن: "+r.lastName+" | تخلفات: "+r.violations+" | آخرین دلیل: "+r.lastReason+" | بن دائمی: "+r.permanentBan+" | پایان بن: "+r.bannedUntil;c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(msg),false);return 1;})))
          .then(Commands.literal("unban").then(Commands.argument("player",GameProfileArgument.gameProfile()).executes(c->{GameProfile gp=one(GameProfileArgument.getGameProfiles(c,"player"));ServerAntiCheat.DATA.unban(gp.getId());c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("بن بازیکن لغو شد."),true);return 1;})))
          .then(Commands.literal("reset").then(Commands.argument("player",GameProfileArgument.gameProfile()).executes(c->{GameProfile gp=one(GameProfileArgument.getGameProfiles(c,"player"));ServerAntiCheat.DATA.reset(gp.getId());c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("مرحله و سابقه مجازات بازنشانی شد."),true);return 1;})))
          .then(Commands.literal("ban").then(Commands.argument("player",GameProfileArgument.gameProfile()).then(Commands.argument("time",net.minecraft.commands.arguments.StringArgumentType.word()).executes(c->{GameProfile gp=one(GameProfileArgument.getGameProfiles(c,"player"));String t=net.minecraft.commands.arguments.StringArgumentType.getString(c,"time");long ms=parseTime(t);ServerAntiCheat.DATA.manualBan(gp.getId(),gp.getName(),ms);c.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal("محرومیت مدیریتی ثبت شد."),true);return 1;})))));
    }
    private static GameProfile one(Collection<GameProfile> p){if(p.isEmpty())throw new IllegalArgumentException("Player not found");return p.iterator().next();}
    private static long parseTime(String s){if(s.equalsIgnoreCase("perm"))return -1;Matcher m=Pattern.compile("(\\d+)([smhd])",Pattern.CASE_INSENSITIVE).matcher(s);if(!m.matches())throw new IllegalArgumentException("Use 30m, 2h, 1d or perm");long n=Long.parseLong(m.group(1));return switch(m.group(2).toLowerCase()){case "s"->TimeUnit.SECONDS.toMillis(n);case "m"->TimeUnit.MINUTES.toMillis(n);case "h"->TimeUnit.HOURS.toMillis(n);default->TimeUnit.DAYS.toMillis(n);};}
}
