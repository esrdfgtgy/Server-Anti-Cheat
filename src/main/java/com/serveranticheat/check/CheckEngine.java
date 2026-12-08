
package com.serveranticheat.check;

import com.serveranticheat.ServerAntiCheat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class CheckEngine {

    private static final class State {
        double lastX, lastY, lastZ;
        int ticks, flags, attacks, fastBreaks, oreSamples, hiddenOreSamples;
        long lastFlag, windowStart, lastAttack;
        String pending = "";
        long pendingUntil;
    }

    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    public CheckEngine() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(this::onTick);
    }

    private void flag(ServerPlayer p, State s, String check, String detail) {
        long now = System.currentTimeMillis();

        if (!check.equals(s.pending) || now > s.pendingUntil) {
            s.pending = check;
            s.pendingUntil = now + 20_000L;
            s.flags = 0;
        }

        s.flags++;
        s.lastFlag = now;

        ServerAntiCheat.LOGGER.warn(
            "[Server Anti-Cheat] Suspicious {}: {} ({}) evidence={}/3",
            check, p.getGameProfile().getName(), detail, s.flags
        );

        if (s.flags == 1) {
            p.sendSystemMessage(
                net.minecraft.network.chat.Component.literal(
                    "[Server Anti-Cheat] رفتار مشکوک شناسایی شد؛ لطفاً از ابزار غیرمجاز استفاده نکنید."
                )
            );
        }

        if (s.flags >= 3) {
            s.flags = 0;
            s.pending = "";
            ServerAntiCheat.DATA.violation(p, check + ": " + detail);
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            states.put(p.getUUID(), new State());
            ServerAntiCheat.DATA.enforceLogin(p);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        states.remove(e.getEntity().getUUID());
    }

    private void onTick(TickEvent.PlayerTickEvent.Post e) {
        if (!(e.player() instanceof ServerPlayer p)
                || p.isSpectator()
                || p.isCreative()) {
            return;
        }

        State s = states.computeIfAbsent(p.getUUID(), k -> new State());

        double x = p.getX();
        double y = p.getY();
        double z = p.getZ();

        if (s.ticks > 0 && p.level().isLoaded(p.blockPosition())) {
            double dx = x - s.lastX;
            double dz = z - s.lastZ;
            double dy = y - s.lastY;
            double horizontal = Math.sqrt(dx * dx + dz * dz);

            boolean exempt = p.isFallFlying()
                    || p.isPassenger()
                    || p.isSwimming()
                    || p.getAbilities().mayfly
                    || p.isInWater()
                    || p.isInLava();

            if (!exempt && p.onGround()
                    && horizontal > 0.82
                    && p.getFoodData().getFoodLevel() > 0) {
                flag(p, s, "Speed",
                        String.format(Locale.ROOT,
                                "horizontal movement %.2f/tick", horizontal));
            }

            if (!exempt && !p.onGround()
                    && !p.isInWater()
                    && !p.isInLava()
                    && dy > 0.95
                    && !p.getAbilities().flying) {
                flag(p, s, "Fly", "unusual upward movement");
            }
        }

        s.lastX = x;
        s.lastY = y;
        s.lastZ = z;
        s.ticks++;
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)
                || p.isCreative()
                || p.isSpectator()) {
            return;
        }

        State s = states.computeIfAbsent(p.getUUID(), k -> new State());

        double reach = p.distanceTo(e.getTarget());

        if (reach > 3.65 && !p.isPassenger()) {
            flag(p, s, "Reach",
                    String.format(Locale.ROOT, "attack distance %.2f", reach));
        }

        long now = System.currentTimeMillis();

        if (now - s.windowStart > 1000) {
            s.windowStart = now;
            s.attacks = 0;
        }

        s.attacks++;

        if (s.attacks > 18) {
            flag(p, s, "AutoClicker",
                    "more than 18 attack events in one second");
        }

        if (now - s.lastAttack < 35) {
            flag(p, s, "KillAura", "very high attack frequency");
        }

        s.lastAttack = now;
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p)
                || p.isCreative()
                || p.isSpectator()) {
            return;
        }

        State s = states.computeIfAbsent(p.getUUID(), k -> new State());

        if (p.getMainHandItem().getDestroySpeed(
                p.level().getBlockState(e.getPos())) > 25.0F) {

            s.fastBreaks++;

            if (s.fastBreaks >= 4) {
                s.fastBreaks = 0;
                flag(p, s, "FastBreak",
                        "repeated high destroy-speed block breaks");
            }
        }

        String blockPath = BuiltInRegistries.BLOCK
                .getKey(e.getState().getBlock()).getPath();

        if (blockPath.contains("_ore")) {
            s.oreSamples++;

            int solidSides = 0;
            BlockPos pos = e.getPos();

            for (Direction dir : Direction.values()) {
                BlockPos near = pos.relative(dir);

                if (p.level().getBlockState(near)
                        .isSolidRender(p.level(), near)) {
                    solidSides++;
                }
            }

            if (solidSides >= 4) {
                s.hiddenOreSamples++;
            }

            if (s.oreSamples >= 8) {
                if (s.hiddenOreSamples >= 7) {
                    flag(p, s, "X-Ray",
                            "high proportion of ores mined while enclosed");
                }

                s.oreSamples = 0;
                s.hiddenOreSamples = 0;
            }
        }
    }
}
