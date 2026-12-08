package com.serveranticheat.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.CommandSourceStack;
import java.io.*;
import java.lang.reflect.Type;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerDataStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Map<UUID, PlayerRecord> records = new ConcurrentHashMap<>();
    private Path file;
    private MinecraftServer server;

    public void load(MinecraftServer server) {
        this.server = server;
        file = server.getServerDirectory().toPath().resolve("config/serveranticheat/players.json");
        try {
            Files.createDirectories(file.getParent());
            if (Files.exists(file)) {
                Type type = new TypeToken<Map<UUID, PlayerRecord>>(){}.getType();
                Map<UUID, PlayerRecord> loaded = GSON.fromJson(Files.readString(file), type);
                if (loaded != null) records.putAll(loaded);
            }
        } catch (Exception e) { com.serveranticheat.ServerAntiCheat.LOGGER.error("Could not load player data", e); }
    }
    public synchronized void save() {
        if (file == null) return;
        try { Files.createDirectories(file.getParent()); Path tmp=file.resolveSibling("players.json.tmp"); Files.writeString(tmp,GSON.toJson(records)); try { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); } catch (AtomicMoveNotSupportedException ignored) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); } }
        catch (Exception e) { com.serveranticheat.ServerAntiCheat.LOGGER.error("Could not save player data", e); }
    }
    public PlayerRecord get(ServerPlayer p) { return records.computeIfAbsent(p.getUUID(), id -> new PlayerRecord(id,p.getGameProfile().getName())); }
    public PlayerRecord find(UUID id) { return records.get(id); }
    public Collection<PlayerRecord> all() { return records.values(); }
    public void violation(ServerPlayer p, String reason) {
        PlayerRecord r=get(p); long now=System.currentTimeMillis();
        r.violations++; r.lastViolationAt=now; r.lastReason=reason; r.lastName=p.getGameProfile().getName();
        long duration = r.violations==1 ? 30*60*1000L : r.violations==2 ? 24*60*60*1000L : -1;
        if (duration<0) { r.permanentBan=true; r.bannedUntil=0; }
        else { r.permanentBan=false; r.bannedUntil=now+duration; }
        save();
        String punishment = r.permanentBan ? "دائمی" : (duration/60000L)+" دقیقه";
        p.connection.disconnect(Component.literal("[Server Anti-Cheat] تخلف تأیید شد: "+reason+" | مدت محرومیت: "+punishment));
        com.serveranticheat.ServerAntiCheat.LOGGER.warn("[Server Anti-Cheat] {} ({}) violation: {} | count={} | punishment={}",r.lastName,r.uuid,reason,r.violations,punishment);
    }
    public void unban(UUID id) { PlayerRecord r=records.get(id); if(r!=null){r.permanentBan=false;r.bannedUntil=0;save();} }
    public void reset(UUID id) { PlayerRecord r=records.get(id); if(r!=null){r.violations=0;r.permanentBan=false;r.bannedUntil=0;r.lastReason="";r.lastViolationAt=0;save();} }
    public void manualBan(UUID id,String name,long millis) { PlayerRecord r=records.computeIfAbsent(id,k->new PlayerRecord(id,name));r.lastName=name;r.permanentBan=millis<0;r.bannedUntil=millis<0?0:System.currentTimeMillis()+millis;save(); if(server!=null){ServerPlayer p=server.getPlayerList().getPlayer(id);if(p!=null)p.connection.disconnect(Component.literal("[Server Anti-Cheat] محرومیت مدیریتی"));} }
    public void enforceLogin(ServerPlayer p) {
        PlayerRecord r=records.get(p.getUUID()); if(r==null)return; long now=System.currentTimeMillis();
        if(r.permanentBan || r.bannedUntil>now) { long left=Math.max(0,r.bannedUntil-now); p.connection.disconnect(Component.literal("[Server Anti-Cheat] شما محروم هستید. "+(r.permanentBan?"بن دائمی":"زمان باقی‌مانده: "+(left/60000+1)+" دقیقه"))); }
        else if(r.bannedUntil>0){r.bannedUntil=0;save();}
    }
}
