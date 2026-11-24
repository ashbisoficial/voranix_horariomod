package com.horarioserver;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.time.format.DateTimeFormatter;

/** Configuración persistente en config/horarioserver.json */
public class ScheduleConfig {
    public static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("horarioserver.json");

    private static ScheduleConfig INSTANCE = new ScheduleConfig();

    public boolean enabled = false;                 // desactivado por defecto para no bloquear a nadie al instalar
    public String openTime = "08:00";               // hora de apertura
    public String closeTime = "22:00";              // hora de cierre
    public String timezone = ZoneId.systemDefault().getId();
    public String kickMessage = "El servidor está cerrado. Horario: {open} - {close} ({zone}).";
    public String closingMessage = "El servidor cierra en {minutes} minuto(s). Se expulsará a los jugadores sin OP.";
    public int[] warnMinutes = {10, 5};
    public int countdownMinutes = 30;               // minutos antes del cierre en que aparece el contador regresivo (0 = desactivado)
    public String countdownPrefix = "Cierra en";    // texto antes del tiempo en la action bar, ej: "Cierra en 29:45"

    // ---- Sala de espera / inicio sincronizado ----
    public boolean lobbyEnabled = false;
    public int expectedPlayers = 36;                // total esperado (se muestra X/36)
    public boolean lobbyHasPos = false;
    public String lobbyDimension = "minecraft:overworld";
    public double lobbyX, lobbyY = 100, lobbyZ;
    public float lobbyYaw = 0f;
    public int cinematicSeconds = 0;                // duración de la cinemática (jugadores quietos pero ya ven). 0 = sin cinemática
    public List<String> startCommands = new ArrayList<>();  // comandos de consola al iniciar, ej: "function micinematica:play"
    public long releasedAt = 0L;                    // momento del último inicio (se reinicia solo cada día a la hora de apertura)
    public boolean useLogos = true;                 // requiere el resource pack con la fuente horarioserver:lobby
    public String waitingSubtitle = "{count}/{expected} jugadores conectados";
    public String staffBar = "[Staff] En sala de espera: {count}/{expected} - /horario iniciar para habilitar la entrada";

    public static ScheduleConfig get() { return INSTANCE; }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader r = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
                    ScheduleConfig c = GSON.fromJson(r, ScheduleConfig.class);
                    if (c != null) INSTANCE = c;
                }
            }
            INSTANCE.validate();
        } catch (Exception e) {
            HorarioServer.LOGGER.error("No se pudo leer {}, usando valores por defecto", FILE, e);
            INSTANCE = new ScheduleConfig();
        }
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE, StandardCharsets.UTF_8)) {
                GSON.toJson(INSTANCE, w);
            }
        } catch (IOException e) {
            HorarioServer.LOGGER.error("No se pudo guardar {}", FILE, e);
        }
    }

    private void validate() {
        try { LocalTime.parse(openTime, FMT); } catch (Exception e) { openTime = "08:00"; }
        try { LocalTime.parse(closeTime, FMT); } catch (Exception e) { closeTime = "22:00"; }
        try { ZoneId.of(timezone); } catch (DateTimeException e) { timezone = ZoneId.systemDefault().getId(); }
        if (warnMinutes == null) warnMinutes = new int[0];
        if (startCommands == null) startCommands = new ArrayList<>();
        if (cinematicSeconds < 0) cinematicSeconds = 0;
        if (countdownMinutes < 0) countdownMinutes = 0;
    }

    public LocalTime open() { return LocalTime.parse(openTime, FMT); }
    public LocalTime close() { return LocalTime.parse(closeTime, FMT); }
    public ZoneId zone() { return ZoneId.of(timezone); }

    /** ¿El servidor está abierto para jugadores normales ahora mismo? */
    public boolean isOpenNow() {
        if (!enabled) return true;
        LocalTime now = ZonedDateTime.now(zone()).toLocalTime();
        LocalTime o = open(), c = close();
        if (o.equals(c)) return true;                       // 24h abierto
        if (o.isBefore(c)) return !now.isBefore(o) && now.isBefore(c);
        return !now.isBefore(o) || now.isBefore(c);         // horario que cruza medianoche
    }

    /** Segundos hasta el próximo cierre (solo útil si está abierto). */
    public long secondsUntilClose() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        ZonedDateTime target = now.with(close());
        if (!target.isAfter(now)) target = target.plusDays(1);
        return Duration.between(now, target).getSeconds();
    }

    public String format(String template) {
        return template.replace("{open}", openTime).replace("{close}", closeTime).replace("{zone}", timezone);
    }

    /** Última vez que se cumplió la hora de apertura (inicio del "día" del servidor). */
    public ZonedDateTime lastOpen() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        ZonedDateTime t = now.with(open());
        return t.isAfter(now) ? t.minusDays(1) : t;
    }

    /** ¿Ya se dio el inicio de hoy? */
    public boolean isReleased() {
        return releasedAt >= lastOpen().toInstant().toEpochMilli();
    }
}
