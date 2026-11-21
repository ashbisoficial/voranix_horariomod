package com.horarioserver;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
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
    private static int cinematicTicks = -1;   // >=0 mientras dura la cinemática

    public static boolean isCinematic() { return cinematicTicks >= 0; }

    public static boolean isWaiting(ServerPlayer p) { return waiting.containsKey(p.getUUID()); }
    public static int count() { return waiting.size(); }

    // ---------------- pantalla de espera ----------------

    private static Component logos(ScheduleConfig cfg) {
        if (!cfg.useLogos) return Component.literal("VORANIX");
        Style f = Style.EMPTY.withFont(new ResourceLocation("horarioserver", "lobby"));
        return Component.literal("\uE001").withStyle(f)            // DoraKing
            .append(Component.literal("  "))
            .append(Component.literal("\uE002").withStyle(f))      // Voranix
            .append(Component.literal("  "))
            .append(Component.literal("\uE000").withStyle(f));     // Voranix Studio
    }

    /** Pantalla oscura (ceguera) + logos + contador. Sin parpadeo: fade 0 y se refresca cada segundo. */
    private static void showScreen(ServerPlayer p, int count) {
        ScheduleConfig cfg = ScheduleConfig.get();
        String sub = cfg.waitingSubtitle.replace("{count}", String.valueOf(count)).replace("{expected}", String.valueOf(cfg.expectedPlayers));
        p.connection.send(new ClientboundSetTitlesAnimationPacket(0, 200, 0));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(sub)));
        p.connection.send(new ClientboundSetTitleTextPacket(logos(cfg)));
    }

    private static void clearScreen(ServerPlayer p) {
        p.connection.send(new ClientboundClearTitlesPacket(true));
    }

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
        if (isCinematic()) p.removeEffect(MobEffects.BLINDNESS);
        waiting.put(p.getUUID(), new Entry(dim, x, y, z, yr, xr, mode, p.getX(), p.getY(), p.getZ()));
        if (!isCinematic()) showScreen(p, waiting.size());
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
        clearScreen(p);
        p.setGameMode(e.mode());
        ServerLevel lv = p.server.getLevel(e.dim());
        if (lv != null) p.teleportTo(lv, e.x(), e.y(), e.z(), e.yRot(), e.xRot());
    }

    public static void onLogout(ServerPlayer p) {
        Entry e = waiting.remove(p.getUUID());
        if (e != null) restore(p, e);   // el evento ocurre antes de guardar sus datos
    }

    // ---------------- inicio ----------------

    /** El staff inicia: se quita la ceguera, corre la cinemática y al terminar todos quedan libres a la vez. */
    public static boolean start(MinecraftServer server) {
        ScheduleConfig cfg = ScheduleConfig.get();
        if (cfg.isReleased() || isCinematic()) return false;

        for (UUID id : waiting.keySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) { p.removeEffect(MobEffects.BLINDNESS); clearScreen(p); }
        }
        for (String c : cfg.startCommands) {
            if (c == null || c.isBlank()) continue;
            String cmd = c.startsWith("/") ? c.substring(1) : c;
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
        }
        if (cfg.cinematicSeconds <= 0) finish(server);
        else cinematicTicks = cfg.cinematicSeconds * 20;
        return true;
    }

    /** Fin de la cinemática: todos pueden moverse y jugar normal. */
    private static void finish(MinecraftServer server) {
        ScheduleConfig cfg = ScheduleConfig.get();
        cinematicTicks = -1;
        cfg.releasedAt = System.currentTimeMillis();
        ScheduleConfig.save();
        for (UUID id : new ArrayList<>(waiting.keySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            Entry e = waiting.remove(id);
            if (p != null && e != null) restore(p, e);
        }
    }

    // ---------------- tick ----------------

    public static void tick(MinecraftServer server) {
        ScheduleConfig cfg = ScheduleConfig.get();
        int tc = server.getTickCount();

        // Cinemática en curso
        if (cinematicTicks >= 0 && --cinematicTicks < 0) { finish(server); return; }

        // Mantener a los jugadores quietos (no durante la cinemática, para no pelear con la cámara)
        if (tc % 4 == 0 && !isCinematic()) {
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
        if (isCinematic()) return;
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
        String sb = cfg.staffBar.replace("{count}", String.valueOf(count)).replace("{expected}", String.valueOf(cfg.expectedPlayers));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (isWaiting(p)) showScreen(p, count);
            else if (HorarioServer.isStaff(p)) p.sendSystemMessage(Component.literal(sb), true);
        }
    }
}
