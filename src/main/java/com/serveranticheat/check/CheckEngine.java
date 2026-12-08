
package com.serveranticheat.check;

import com.serveranticheat.ServerAntiCheat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class CheckEngine {

    private static final class Evidence {
        int flags;
        long pendingUntil;
    }

    private static final class State {
        double lastX, lastY, lastZ;

        int ticks;
        int attacks;
        int fastBreaks;
        int oreSamples;
        int hiddenOreSamples;

        long windowStart;
        long lastAttack;

        final Map<String, Evidence> evidence = new HashMap<>();
    }

    private final Map<UUID, State> states =
            new ConcurrentHashMap<>();

    public CheckEngine() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(this::onTick);
    }

    private void flag(
            ServerPlayer player,
            State state,
            String check,
            String detail
    ) {

        long now = System.currentTimeMillis();

        Evidence evidence = state.evidence.computeIfAbsent(
                check,
                key -> new Evidence()
        );

        if (now > evidence.pendingUntil) {
            evidence.flags = 0;
        }

        evidence.pendingUntil = now + 20_000L;
        evidence.flags++;

        ServerAntiCheat.LOGGER.warn(
                "[Server Anti-Cheat] Suspicious {}: {} ({}) evidence={}/3",
                check,
                player.getGameProfile().name(),
                detail,
                evidence.flags
        );

        if (evidence.flags == 1) {
            player.sendSystemMessage(
                    Component.literal(
                            "[Server Anti-Cheat] رفتار مشکوک شناسایی شد؛ "
                                    + "لطفاً از ابزار غیرمجاز استفاده نکنید."
                    )
            );
        }

        if (evidence.flags >= 3) {
            state.evidence.remove(check);

            ServerAntiCheat.DATA.violation(
                    player,
                    check + ": " + detail
            );
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {

        if (event.getEntity() instanceof ServerPlayer player) {

            states.put(player.getUUID(), new State());

            ServerAntiCheat.DATA.enforceLogin(player);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        states.remove(event.getEntity().getUUID());
    }

    private void onTick(TickEvent.PlayerTickEvent.Post event) {

        if (!(event.player() instanceof ServerPlayer player)
                || player.isSpectator()
                || player.isCreative()) {
            return;
        }

        State state = states.computeIfAbsent(
                player.getUUID(),
                key -> new State()
        );

        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();

        if (state.ticks > 0
                && player.level().isLoaded(player.blockPosition())) {

            double dx = x - state.lastX;
            double dz = z - state.lastZ;
            double dy = y - state.lastY;

            double horizontal = Math.sqrt(dx * dx + dz * dz);

            boolean exempt =
                    player.isFallFlying()
                    || player.isPassenger()
                    || player.isSwimming()
                    || player.getAbilities().mayfly
                    || player.isInWater()
                    || player.isInLava();

            // Speed check
            if (!exempt
                    && player.onGround()
                    && horizontal > 0.82
                    && player.getFoodData().getFoodLevel() > 0) {

                flag(
                        player,
                        state,
                        "Speed",
                        String.format(
                                Locale.ROOT,
                                "horizontal movement %.2f/tick",
                                horizontal
                        )
                );
            }

            // Fly check
            if (!exempt
                    && !player.onGround()
                    && !player.isInWater()
                    && !player.isInLava()
                    && dy > 0.95
                    && !player.getAbilities().flying) {

                flag(
                        player,
                        state,
                        "Fly",
                        "unusual upward movement"
                );
            }
        }

        state.lastX = x;
        state.lastY = y;
        state.lastZ = z;

        state.ticks++;
    }

    @SubscribeEvent
    public void onAttack(AttackEntityEvent event) {

        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.isCreative()
                || player.isSpectator()) {
            return;
        }

        State state = states.computeIfAbsent(
                player.getUUID(),
                key -> new State()
        );

        // Reach check
        double reach = player.distanceTo(event.getTarget());

        if (reach > 3.65 && !player.isPassenger()) {

            flag(
                    player,
                    state,
                    "Reach",
                    String.format(
                            Locale.ROOT,
                            "attack distance %.2f",
                            reach
                    )
            );
        }

        long now = System.currentTimeMillis();

        // Attack frequency tracking
        if (now - state.windowStart > 1000) {
            state.windowStart = now;
            state.attacks = 0;
        }

        state.attacks++;

        // AutoClicker check
        if (state.attacks > 18) {

            flag(
                    player,
                    state,
                    "AutoClicker",
                    "more than 18 attack events in one second"
            );
        }

        // KillAura frequency indicator
        if (state.lastAttack != 0
                && now - state.lastAttack < 35) {

            flag(
                    player,
                    state,
                    "KillAura",
                    "very high attack frequency"
            );
        }

        state.lastAttack = now;
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent event) {

        if (!(event.getPlayer() instanceof ServerPlayer player)
                || player.isCreative()
                || player.isSpectator()) {
            return;
        }

        State state = states.computeIfAbsent(
                player.getUUID(),
                key -> new State()
        );

        // FastBreak check
        float destroySpeed = player.getMainHandItem().getDestroySpeed(
                player.level().getBlockState(event.getPos())
        );

        if (destroySpeed > 25.0F) {

            state.fastBreaks++;

            if (state.fastBreaks >= 4) {

                state.fastBreaks = 0;

                flag(
                        player,
                        state,
                        "FastBreak",
                        "repeated high destroy-speed block breaks"
                );
            }
        }

        // X-Ray check
        String blockPath = BuiltInRegistries.BLOCK
                .getKey(event.getState().getBlock())
                .getPath();

        if (blockPath.contains("_ore")) {

            state.oreSamples++;

            int solidSides = 0;
            BlockPos pos = event.getPos();

            for (Direction direction : Direction.values()) {

                BlockPos near = pos.relative(direction);

                if (player.level()
                        .getBlockState(near)
                        .isSolidRender()) {

                    solidSides++;
                }
            }

            if (solidSides >= 4) {
                state.hiddenOreSamples++;
            }

            if (state.oreSamples >= 8) {

                if (state.hiddenOreSamples >= 7) {

                    flag(
                            player,
                            state,
                            "X-Ray",
                            "high proportion of ores mined while enclosed"
                    );
                }

                state.oreSamples = 0;
                state.hiddenOreSamples = 0;
            }
        }
    }
}
