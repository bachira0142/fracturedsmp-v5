package com.fracturedlobby.proxy;

import com.fracturedlobby.config.LobbyConfig;
import com.fracturedlobby.util.CooldownMap;
import com.fracturedlobby.util.TextFormatter;
import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Velocity / BungeeCord proxy integration using the standard BungeeCord plugin messaging channel.
 */
public final class ProxyService implements PluginMessageListener {

    public static final String CHANNEL = "BungeeCord";

    private final Plugin plugin;
    private volatile LobbyConfig config;
    private final CooldownMap connectCooldown = new CooldownMap();
    private final ConcurrentHashMap<String, Integer> playerCounts = new ConcurrentHashMap<>();
    private BukkitTask pollTask;

    public ProxyService(Plugin plugin, LobbyConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void start() {
        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        schedulePollTask();
    }

    public void reload(LobbyConfig newConfig) {
        this.config = newConfig;
        if (pollTask != null) {
            pollTask.cancel();
        }
        schedulePollTask();
    }

    private void schedulePollTask() {
        long periodTicks = Math.max(3, config.getProxyPollIntervalSeconds()) * 20L;
        pollTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollPlayerCounts, 40L, periodTicks);
    }

    public void pollPlayerCounts() {
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            return;
        }
        Set<String> targets = new LinkedHashSet<>();
        targets.add("ALL");
        for (LobbyConfig.ServerItemConfig srv : config.getServers().values()) {
            if (srv.proxyName() != null && !srv.proxyName().isBlank()) {
                targets.add(srv.proxyName());
            }
        }
        String defaultSmp = config.getDefaultSmpServer();
        if (defaultSmp != null && !defaultSmp.isBlank()) {
            targets.add(defaultSmp);
        }

        for (String target : targets) {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("PlayerCount");
            out.writeUTF(target);
            carrier.sendPluginMessage(plugin, CHANNEL, out.toByteArray());
        }
    }

    public boolean connect(Player player, String serverName) {
        if (player == null || !player.isOnline() || serverName == null || serverName.isBlank()) {
            return false;
        }
        long cooldownMs = config.getProxyConnectCooldownSeconds() * 1000L;
        if (!connectCooldown.tryAcquire(player.getUniqueId(), cooldownMs)) {
            long remMs = connectCooldown.remainingMillis(player.getUniqueId(), cooldownMs);
            long sec = Math.max(1L, (remMs + 999L) / 1000L);
            player.sendMessage(TextFormatter.mini(
                config.message("connect-cooldown"),
                Map.of("{seconds}", String.valueOf(sec))
            ));
            return false;
        }

        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("Connect");
        out.writeUTF(serverName);
        player.sendPluginMessage(plugin, CHANNEL, out.toByteArray());
        player.sendMessage(TextFormatter.mini(
            config.message("connecting"),
            Map.of("{server}", serverName)
        ));
        return true;
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!CHANNEL.equals(channel) || message.length == 0) {
            return;
        }
        try {
            ByteArrayDataInput in = ByteStreams.newDataInput(message);
            String subChannel = in.readUTF();
            if ("PlayerCount".equals(subChannel)) {
                String server = in.readUTF();
                int count = in.readInt();
                playerCounts.put(server.toLowerCase(Locale.ROOT), Math.max(0, count));
            }
        } catch (IllegalStateException ignored) {
            // Incomplete or unexpected BungeeCord subchannel frame; ignore safely.
        }
    }

    public int getServerCount(String serverName) {
        if (serverName == null || serverName.isBlank()) {
            return 0;
        }
        Integer cached = playerCounts.get(serverName.toLowerCase(Locale.ROOT));
        if (cached != null) {
            return cached;
        }
        if ("all".equalsIgnoreCase(serverName) || "network".equalsIgnoreCase(serverName)) {
            Integer allCount = playerCounts.get("all");
            return allCount != null ? allCount : Bukkit.getOnlinePlayers().size();
        }
        return 0;
    }

    public int getNetworkOnline() {
        return playerCounts.getOrDefault("all", Bukkit.getOnlinePlayers().size());
    }

    public int getSmpOnline() {
        return getServerCount(config.getDefaultSmpServer());
    }

    public void evictPlayer(UUID uuid) {
        connectCooldown.clear(uuid);
    }

    public void shutdown() {
        if (pollTask != null) {
            pollTask.cancel();
            pollTask = null;
        }
        Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
        connectCooldown.clearAll();
    }
}
