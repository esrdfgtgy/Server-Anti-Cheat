
package com.serveranticheat.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerDataStore {

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().create();

    private final Map<UUID, PlayerRecord> records =
            new ConcurrentHashMap<>();

    private Path file;
    private MinecraftServer server;

    public void load(MinecraftServer server) {
        this.server = server;

        file = server.getServerDirectory()
                .resolve("config/serveranticheat/players.json");

        try {
            Files.createDirectories(file.getParent());

            if (Files.exists(file)) {
                Type type = new TypeToken<Map<UUID, PlayerRecord>>() {
                }.getType();

                Map<UUID, PlayerRecord> loaded =
                        GSON.fromJson(Files.readString(file), type);

                if (loaded != null) {
                    records.putAll(loaded);
                }
            }

        } catch (Exception e) {
            com.serveranticheat.ServerAntiCheat.LOGGER.error(
                    "Could not load player data", e
            );
        }
    }

    public synchronized void save() {
        if (file == null) {
            return;
        }

        try {
            Files.createDirectories(file.getParent());

            Path tempFile =
                    file.resolveSibling("players.json.tmp");

            Files.writeString(tempFile, GSON.toJson(records));

            try {
                Files.move(
                        tempFile,
                        file,
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(
                        tempFile,
                        file,
                        StandardCopyOption.REPLACE_EXISTING
                );
            }

        } catch (Exception e) {
            com.serveranticheat.ServerAntiCheat.LOGGER.error(
                    "Could not save player data", e
            );
        }
    }

    public PlayerRecord get(ServerPlayer player) {
        return records.computeIfAbsent(
                player.getUUID(),
                id -> new PlayerRecord(
                        id,
                        player.getGameProfile().name()
                )
        );
    }

    public PlayerRecord find(UUID id) {
        return records.get(id);
    }

    public Collection<PlayerRecord> all() {
        return records.values();
    }

    public void violation(ServerPlayer player, String reason) {

        PlayerRecord record = get(player);
        long now = System.currentTimeMillis();

        record.violations++;
        record.cheaterTag = true;
        applyCheaterTag(player);
        record.lastViolationAt = now;
        record.lastReason = reason;
        record.lastName = player.getGameProfile().name();

        long duration =
                record.violations == 1
                        ? 30 * 60 * 1000L
                        : record.violations == 2
                        ? 24 * 60 * 60 * 1000L
                        : -1;

        if (duration < 0) {
            record.permanentBan = true;
            record.bannedUntil = 0;
        } else {
            record.permanentBan = false;
            record.bannedUntil = now + duration;
        }

        save();

        String punishment = record.permanentBan
                ? "دائمی"
                : (duration / 60000L) + " دقیقه";

        player.connection.disconnect(
                Component.literal(
                        "[Server Anti-Cheat] تخلف تأیید شد: "
                                + reason
                                + " | مدت محرومیت: "
                                + punishment
                )
        );

        com.serveranticheat.ServerAntiCheat.LOGGER.warn(
                "[Server Anti-Cheat] {} ({}) violation: {} | count={} | punishment={}",
                record.lastName,
                record.uuid,
                reason,
                record.violations,
                punishment
        );
    }

    /** Adds the persistent red prefix used by vanilla nametags and the TAB list. */
    public void applyCheaterTag(ServerPlayer player) {
        if (server == null) return;
        PlayerRecord record = records.get(player.getUUID());
        if (record == null || !record.cheaterTag) return;

        Scoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam("sac_cheaters");
        if (team == null) {
            team = scoreboard.addPlayerTeam("sac_cheaters");
            team.setPlayerPrefix(Component.literal("[CHEATER] ").withStyle(ChatFormatting.RED));
        }
        scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
    }

    /** Removes the persistent cheater marker without changing violation history. */
    public void unmark(UUID id) {
        PlayerRecord record = records.get(id);
        if (record == null) return;
        record.cheaterTag = false;
        if (server != null) {
            ServerPlayer online = server.getPlayerList().getPlayer(id);
            if (online != null) {
                PlayerTeam team = server.getScoreboard().getPlayerTeam("sac_cheaters");
                if (team != null) server.getScoreboard().removePlayerFromTeam(online.getScoreboardName(), team);
            }
        }
        save();
    }

    public void applyTagOnJoin(ServerPlayer player) {
        applyCheaterTag(player);
    }

    public void unban(UUID id) {
        PlayerRecord record = records.get(id);

        if (record != null) {
            record.permanentBan = false;
            record.bannedUntil = 0;
            save();
        }
    }

    public void reset(UUID id) {
        PlayerRecord record = records.get(id);

        if (record != null) {
            record.violations = 0;
            record.permanentBan = false;
            record.bannedUntil = 0;
            record.lastReason = "";
            record.lastViolationAt = 0;
            save();
        }
    }

    public void manualBan(UUID id, String name, long millis) {

        PlayerRecord record = records.computeIfAbsent(
                id,
                key -> new PlayerRecord(id, name)
        );

        record.lastName = name;
        record.permanentBan = millis < 0;

        record.bannedUntil = millis < 0
                ? 0
                : System.currentTimeMillis() + millis;

        save();

        if (server != null) {
            ServerPlayer player =
                    server.getPlayerList().getPlayer(id);

            if (player != null) {
                player.connection.disconnect(
                        Component.literal(
                                "[Server Anti-Cheat] محرومیت مدیریتی"
                        )
                );
            }
        }
    }

    public void enforceLogin(ServerPlayer player) {

        PlayerRecord record = records.get(player.getUUID());

        if (record == null) {
            return;
        }

        long now = System.currentTimeMillis();

        if (record.permanentBan || record.bannedUntil > now) {

            long remaining =
                    Math.max(0, record.bannedUntil - now);

            player.connection.disconnect(
                    Component.literal(
                            "[Server Anti-Cheat] شما محروم هستید. "
                                    + (record.permanentBan
                                    ? "بن دائمی"
                                    : "زمان باقی‌مانده: "
                                    + (remaining / 60000 + 1)
                                    + " دقیقه")
                    )
            );

        } else if (record.bannedUntil > 0) {

            record.bannedUntil = 0;
            save();
        }
    }
}
