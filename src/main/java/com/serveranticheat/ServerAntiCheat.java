package com.serveranticheat;

import com.mojang.logging.LogUtils;
import com.serveranticheat.check.CheckEngine;
import com.serveranticheat.command.ACCommands;
import com.serveranticheat.data.PlayerDataStore;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(ServerAntiCheat.MOD_ID)
public final class ServerAntiCheat {
    public static final String MOD_ID = "serveranticheat";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final PlayerDataStore DATA = new PlayerDataStore();
    public static final CheckEngine CHECKS = new CheckEngine();

    public ServerAntiCheat() { MinecraftForge.EVENT_BUS.register(this); MinecraftForge.EVENT_BUS.register(CHECKS); }

    @SubscribeEvent public void onCommands(RegisterCommandsEvent event) { ACCommands.register(event.getDispatcher()); }
    @SubscribeEvent public void onStarted(ServerStartedEvent event) { DATA.load(event.getServer()); LOGGER.info("Server Anti-Cheat enabled."); }
    @SubscribeEvent public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) DATA.applyTagOnJoin(player);
    }
    @SubscribeEvent public void onStopping(ServerStoppingEvent event) { DATA.save(); }
}
