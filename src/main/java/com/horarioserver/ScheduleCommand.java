package com.horarioserver;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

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
            + " | Ahora: " + (c.isOpenNow() ? "ABIERTO" : "CERRADO (solo OP)");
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
}
