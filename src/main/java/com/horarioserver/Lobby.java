package com.horarioserver;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sala de espera: jugadores congelados y ciegos hasta que el staff da el inicio. */
public class Lobby {
    private record Entry(ResourceKey<Level> dim, double x, double y, double z, float yRot, float xRot,
                         GameType mode, double holdX, double holdY, double holdZ) {}

    private static final Map<UUID, Entry> waiting = new HashMap<>();

    public static boolean isWaiting(ServerPlayer p) { return waiting.containsKey(p.getUUID()); }
    public static int count() { return waiting.size(); }

    // ---------------- entrada / salida ----------------

    public static void enter(ServerPlayer p) {
        if (isWaiting(p)) return;
        ScheduleConfig cfg = ScheduleConfig.get();
        ResourceKey<Level> dim = p.level().dimension();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        float yr = p.getYRot(), xr = p.getXRot();
        GameType mode = p.gameMode.getGameModeForPlayer();

        if (cfg.lobbyHasPos) {
            ServerLevel lv = p.server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(cfg.lobbyDimension)));
            if (lv != null) p.teleportTo(lv, cfg.lobbyX, cfg.lobbyY, cfg.lobbyZ, cfg.lobbyYaw, 0f);
        }
        p.setGameMode(GameType.ADVENTURE);
        applyEffects(p);
        waiting.put(p.getUUID(), new Entry(dim, x, y, z, yr, xr, mode, p.getX(), p.getY(), p.getZ()));
        p.sendSystemMessage(Component.literal("Estás en la sala de espera. El staff habilitará la entrada para todos al mismo tiempo."));
    }

    private static void applyEffects(ServerPlayer p) {
        int inf = Integer.MAX_VALUE;
        p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, inf, 0, false, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, inf, 10, false, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.JUMP, inf, 128, false, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, inf, 10, false, false, false));
    }

    private static void clearEffects(ServerPlayer p) {
        p.removeEffect(MobEffects.BLINDNESS);
        p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        p.removeEffect(MobEffects.JUMP);
        p.removeEffect(MobEffects.DIG_SLOWDOWN);
    }

    /** Saca al jugador de la sala y le devuelve su posición y modo de juego originales. */
    private static void restore(ServerPlayer p, Entry e) {
        clearEffects(p);
        p.setGameMode(e.mode());
        ServerLevel lv = p.server.getLevel(e.dim());
        if (lv != null) p.teleportTo(lv, e.x(), e.y(), e.z(), e.yRot(), e.xRot());
    }

    public static void onLogout(ServerPlayer p) {
        Entry e = waiting.remove(p.getUUID());
        if (e != null) restore(p, e);   // el evento ocurre antes de guardar sus datos
    }

    // ---------------- inicio ----------------

    /** El staff habilita la entrada: todos salen de la sala en el mismo tick. */
    public static boolean start(MinecraftServer server) {
        ScheduleConfig cfg = ScheduleConfig.get();
        if (cfg.isReleased()) return false;
        cfg.releasedAt = System.currentTimeMillis();
        ScheduleConfig.save();
        for (UUID id : new ArrayList<>(waiting.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Entry e = waiting.remove(id);
            if (p != null && e != null) restore(p, e);
        }
        return true;
    }

    // ---------------- tick ----------------

    public static void tick(MinecraftServer server) {
        ScheduleConfig cfg = ScheduleConfig.get();
        int tc = server.getTickCount();

        // Mantener a los jugadores quietos
        if (tc % 4 == 0) {
            for (UUID id : new ArrayList<>(waiting.keySet())) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                Entry e = waiting.get(id);
                if (p == null || e == null) { waiting.remove(id); continue; }
                double dx = p.getX() - e.holdX(), dy = p.getY() - e.holdY(), dz = p.getZ() - e.holdZ();
                if (dx * dx + dy * dy + dz * dz > 0.25) {
                    p.connection.teleport(e.holdX(), e.holdY(), e.holdZ(), p.getYRot(), p.getXRot());
                }
            }
        }

        if (tc % 20 != 0) return;

        // Sala desactivada, o ya habilitada hoy: liberar a quien quede
        if (!cfg.lobbyEnabled || cfg.isReleased()) {
            for (UUID id : new ArrayList<>(waiting.keySet())) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                Entry e = waiting.remove(id);
                if (p != null && e != null) restore(p, e);
            }
            return;
        }

        // Si alguien recibe OP mientras espera, se libera
        for (UUID id : new ArrayList<>(waiting.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && HorarioServer.isStaff(p)) restore(p, waiting.remove(id));
        }

        int count = waiting.size();
        String wb = cfg.waitingBar.replace("{count}", String.valueOf(count)).replace("{expected}", String.valueOf(cfg.expectedPlayers));
        String sb = cfg.staffBar.replace("{count}", String.valueOf(count)).replace("{expected}", String.valueOf(cfg.expectedPlayers));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (isWaiting(p)) p.sendSystemMessage(Component.literal(wb), true);
            else if (HorarioServer.isStaff(p)) p.sendSystemMessage(Component.literal(sb), true);
        }
    }
}
