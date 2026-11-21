package com.horarioserver;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;

public class ScheduleCommand {
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("horario")
            .requires(s -> s.hasPermission(2))
            .executes(c -> status(c.getSource()))
            .then(Commands.literal("estado").executes(c -> status(c.getSource())))
            .then(Commands.literal("on").executes(c -> toggle(c.getSource(), true)))
            .then(Commands.literal("off").executes(c -> toggle(c.getSource(), false)))
            .then(Commands.literal("set")
                .then(Commands.argument("apertura", StringArgumentType.word())
                    .then(Commands.argument("cierre", StringArgumentType.word())
                        .executes(c -> set(c.getSource(),
                            StringArgumentType.getString(c, "apertura"),
                            StringArgumentType.getString(c, "cierre"))))))
            .then(Commands.literal("zona")
                .then(Commands.argument("zona", StringArgumentType.greedyString())
                    .executes(c -> zone(c.getSource(), StringArgumentType.getString(c, "zona")))))
            .then(Commands.literal("iniciar").executes(c -> startNow(c.getSource())))
            .then(Commands.literal("sala")
                .then(Commands.literal("on").executes(c -> lobby(c.getSource(), true)))
                .then(Commands.literal("off").executes(c -> lobby(c.getSource(), false)))
                .then(Commands.literal("esperados")
                    .then(Commands.argument("n", IntegerArgumentType.integer(1, 1000))
                        .executes(c -> expected(c.getSource(), IntegerArgumentType.getInteger(c, "n")))))
                .then(Commands.literal("pos").executes(c -> lobbyPos(c.getSource()))))
            .then(Commands.literal("recargar").executes(c -> {
                ScheduleConfig.load();
                c.getSource().sendSuccess(() -> Component.literal("Configuración recargada."), true);
                return 1;
            })));
    }

    private static int status(CommandSourceStack s) {
        ScheduleConfig c = ScheduleConfig.get();
        String msg = "Horario: " + (c.enabled ? "ACTIVADO" : "DESACTIVADO")
            + " | Apertura: " + c.openTime + " | Cierre: " + c.closeTime
            + " | Zona: " + c.timezone
            + " | Ahora: " + (c.isOpenNow() ? "ABIERTO" : "CERRADO (solo OP)")
            + " | Sala: " + (c.lobbyEnabled ? "ON (" + Lobby.count() + "/" + c.expectedPlayers + " esperando, "
                + (c.isReleased() ? "ya iniciado hoy" : "sin iniciar")
                 + ")" : "OFF");
        s.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    private static int toggle(CommandSourceStack s, boolean on) {
        ScheduleConfig c = ScheduleConfig.get();
        c.enabled = on;
        ScheduleConfig.save();
        s.sendSuccess(() -> Component.literal("Restricción de horario " + (on ? "activada." : "desactivada.")), true);
        return 1;
    }

    private static int set(CommandSourceStack s, String open, String close) {
        try {
            LocalTime.parse(open, ScheduleConfig.FMT);
            LocalTime.parse(close, ScheduleConfig.FMT);
        } catch (Exception e) {
            s.sendFailure(Component.literal("Formato inválido. Usa HH:mm en 24h, ej: /horario set 08:00 22:00"));
            return 0;
        }
        ScheduleConfig c = ScheduleConfig.get();
        c.openTime = open;
        c.closeTime = close;
        ScheduleConfig.save();
        s.sendSuccess(() -> Component.literal("Horario diario: abre " + open + ", cierra " + close + " (" + c.timezone + ")."), true);
        return 1;
    }

    private static int zone(CommandSourceStack s, String zone) {
        try {
            ZoneId.of(zone.trim());
        } catch (DateTimeException e) {
            s.sendFailure(Component.literal("Zona inválida. Ejemplo: America/Santiago, America/Mexico_City, Europe/Madrid"));
            return 0;
        }
        ScheduleConfig c = ScheduleConfig.get();
        c.timezone = zone.trim();
        ScheduleConfig.save();
        s.sendSuccess(() -> Component.literal("Zona horaria: " + c.timezone), true);
        return 1;
    }

    private static int startNow(CommandSourceStack s) {
        ScheduleConfig c = ScheduleConfig.get();
        if (!c.lobbyEnabled) { s.sendFailure(Component.literal("La sala de espera está desactivada (/horario sala on).")); return 0; }
        if (!Lobby.start(s.getServer())) { s.sendFailure(Component.literal("La entrada ya fue habilitada hoy.")); return 0; }
        s.sendSuccess(() -> Component.literal("Entrada habilitada para " + Lobby.count() + " jugadores en espera."), true);
        return 1;
    }

    private static int lobby(CommandSourceStack s, boolean on) {
        ScheduleConfig c = ScheduleConfig.get();
        c.lobbyEnabled = on;
        ScheduleConfig.save();
        int sent = 0;
        if (on && !c.isReleased()) {
            for (ServerPlayer p : s.getServer().getPlayerList().getPlayers()) {
                if (!HorarioServer.isStaff(p) && !Lobby.isWaiting(p)) { Lobby.enter(p); sent++; }
            }
        }
        final int n = sent;
        s.sendSuccess(() -> Component.literal("Sala de espera " + (on ? "activada." : "desactivada.")
            + (n > 0 ? " " + n + " jugador(es) ya conectado(s) enviado(s) a la sala." : "")), true);
        return 1;
    }

    private static int expected(CommandSourceStack s, int n) {
        ScheduleConfig.get().expectedPlayers = n;
        ScheduleConfig.save();
        s.sendSuccess(() -> Component.literal("Jugadores esperados: " + n), true);
        return 1;
    }

    private static int lobbyPos(CommandSourceStack s) {
        try {
            var p = s.getPlayerOrException();
            ScheduleConfig c = ScheduleConfig.get();
            c.lobbyHasPos = true;
            c.lobbyDimension = p.level().dimension().location().toString();
            c.lobbyX = p.getX(); c.lobbyY = p.getY(); c.lobbyZ = p.getZ(); c.lobbyYaw = p.getYRot();
            ScheduleConfig.save();
            s.sendSuccess(() -> Component.literal("Posición de la sala guardada aquí."), true);
            return 1;
        } catch (Exception e) {
            s.sendFailure(Component.literal("Ejecuta este comando como jugador."));
            return 0;
        }
    }
}
