package com.horarioserver;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(HorarioServer.MODID)
public class HorarioServer {
    public static final String MODID = "horarioserver";
    public static final Logger LOGGER = LogUtils.getLogger();

    private boolean wasOpen = true;
    private long lastWarnedMinute = -1;

    public HorarioServer() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onCommands(RegisterCommandsEvent e) {
        ScheduleCommand.register(e.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent e) {
        ScheduleConfig.load();
        wasOpen = ScheduleConfig.get().isOpenNow();
    }

    /** Bloquea el ingreso fuera de horario (los OP siempre pasan). */
    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ScheduleConfig cfg = ScheduleConfig.get();
        if (isStaff(p)) return;
        if (!cfg.isOpenNow()) { kick(p); return; }
        if (cfg.lobbyEnabled && !cfg.isReleased()) Lobby.enter(p);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Lobby.onLogout(p);
    }

    // ---- Los jugadores en sala de espera no pueden interactuar ni ser dañados ----
    @SubscribeEvent
    public void onInteract(PlayerInteractEvent e) {
        if (e.isCancelable() && e.getEntity() instanceof ServerPlayer p && Lobby.isWaiting(p)) e.setCanceled(true);
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent e) {
        if (e.getPlayer() instanceof ServerPlayer p && Lobby.isWaiting(p)) e.setCanceled(true);
    }

    @SubscribeEvent
    public void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Lobby.isWaiting(p)) e.setCanceled(true);
    }

    @SubscribeEvent
    public void onAttack(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Lobby.isWaiting(p)) e.setCanceled(true);
        if (e.getSource().getEntity() instanceof ServerPlayer a && Lobby.isWaiting(a)) e.setCanceled(true);
    }

    /** Cada segundo: avisos previos al cierre y expulsión al cerrar. */
    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = e.getServer();
        Lobby.tick(server);
        if (server.getTickCount() % 20 != 0) return;

        ScheduleConfig cfg = ScheduleConfig.get();
        if (!cfg.enabled) { wasOpen = true; lastWarnedMinute = -1; return; }

        boolean open = cfg.isOpenNow();
        if (open) {
            long secs = cfg.secondsUntilClose();
            long minsLeft = (secs + 59) / 60;

            // Contador regresivo en la action bar los últimos cfg.countdownMinutes minutos antes del cierre
            if (cfg.countdownMinutes > 0 && secs <= cfg.countdownMinutes * 60L) {
                Component bar = Component.literal("§6" + cfg.countdownPrefix + " " + formatCountdown(secs));
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (!isStaff(p)) p.sendSystemMessage(bar, true);
                }
            }

            int maxWarn = 0;
            for (int w : cfg.warnMinutes) if (w > maxWarn) maxWarn = w;

            for (int w : cfg.warnMinutes) {
                if (minsLeft == w && secs <= w * 60L && lastWarnedMinute != w) {
                    lastWarnedMinute = w;
                    String text = cfg.closingMessage.replace("{minutes}", String.valueOf(w));
                    Component chat = Component.literal("[Horario] " + text);
                    Component title = Component.literal("§e§l¡ATENCIÓN!");
                    Component subtitle = Component.literal(text);
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        if (isStaff(p)) continue;
                        p.sendSystemMessage(chat);
                        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
                        p.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
                        p.connection.send(new ClientboundSetTitleTextPacket(title));
                    }
                }
            }
            if (minsLeft > maxWarn + 1) lastWarnedMinute = -1;
        } else {
            lastWarnedMinute = -1;
            // Cerrado: expulsar a todo jugador sin OP (también cubre cambios de horario o de OP en caliente)
            for (ServerPlayer p : server.getPlayerList().getPlayers().toArray(new ServerPlayer[0])) {
                if (!isStaff(p)) kick(p);
            }
        }
        wasOpen = open;
    }

    private static String formatCountdown(long totalSeconds) {
        long m = totalSeconds / 60, s = totalSeconds % 60;
        return String.format("%d:%02d", m, s);
    }

    public static boolean isStaff(ServerPlayer p) {
        return p.server.getPlayerList().isOp(p.getGameProfile());
    }

    private static void kick(ServerPlayer p) {
        p.connection.disconnect(Component.literal(ScheduleConfig.get().format(ScheduleConfig.get().kickMessage)));
    }
}
