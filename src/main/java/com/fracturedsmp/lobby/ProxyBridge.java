package com.fracturedsmp.lobby;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;

/**
 * Velocity / BungeeCord plugin messaging bridge for server transfers and live player counts.
 * Requires bungee-plugin-message-channel = true in velocity.toml.
 */
public final class ProxyBridge implements PluginMessageListener {
    public static final String CHANNEL = "BungeeCord";

    private final FracturedLobbyPlugin plugin;
    private final Map<String, Integer> serverCounts = new ConcurrentHashMap<>();
    private final Map<UUID, Long> connectCooldowns = new ConcurrentHashMap<>();
    private BukkitTask pollTask;

    public ProxyBridge(FracturedLobbyPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, this);
        pollTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollAllCounts, 40L, 200L);
    }

    public void stop() {
        if (pollTask != null) {
            pollTask.cancel();
            pollTask = null;
        }
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
    }

    public void clearCooldown(UUID uuid) {
        connectCooldowns.remove(uuid);
    }

    public boolean connect(Player player, String targetServer) {
        if (player == null || !player.isOnline() || targetServer == null || targetServer.isBlank()) {
            return false;
        }
        long cooldownMs = Math.max(0L, plugin.getConfig().getLong("proxy.connect-cooldown-seconds", 2L)) * 1000L;
        long now = System.currentTimeMillis();
        Long last = connectCooldowns.get(player.getUniqueId());
        if (cooldownMs > 0L && last != null && (now - last) < cooldownMs) {
            String msg = plugin.getConfig().getString(
                    "proxy.cooldown-message",
                    "<red>Please wait a moment before switching servers again.");
            player.sendMessage(TextUtil.parse(msg));
            return false;
        }
        connectCooldowns.put(player.getUniqueId(), now);

        String server = targetServer.trim();
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF("Connect");
            out.writeUTF(server);
            player.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
            String msg = plugin.getConfig().getString(
                    "proxy.connecting-message",
                    "<#3fe0d0>✦ <gray>Sending you to <white>{server}</white>...");
            player.sendMessage(TextUtil.parse(msg.replace("{server}", server)));
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("Could not send Connect message for " + player.getName() + ": " + e.getMessage());
            return false;
        }
    }

    public int onlineCount(String server) {
        if (server == null || server.isBlank()) {
            return Bukkit.getOnlinePlayers().size();
        }
        String key = server.trim().toLowerCase(Locale.ROOT);
        Integer cached = serverCounts.get(key);
        if (cached != null) {
            return cached;
        }
        if (key.equals("all") || key.equals("lobby")) {
            return Bukkit.getOnlinePlayers().size();
        }
        return 0;
    }

    public void pollAllCounts() {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        if (online.isEmpty()) {
            return;
        }
        Player carrier = online.iterator().next();
        sendCountRequest(carrier, "ALL");
        List<String> servers = plugin.getConfig().getStringList("proxy.tracked-servers");
        for (String server : servers) {
            if (server != null && !server.isBlank()) {
                sendCountRequest(carrier, server.trim());
            }
        }
    }

    private void sendCountRequest(Player carrier, String server) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF("PlayerCount");
            out.writeUTF(server);
            carrier.sendPluginMessage(plugin, CHANNEL, bytes.toByteArray());
        } catch (IOException ignored) {
            // Proxy channel unavailable until a player finishes proxy handshake.
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel) || message == null || message.length == 0) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String subChannel = in.readUTF();
            if ("PlayerCount".equals(subChannel)) {
                String server = in.readUTF();
                int count = in.readInt();
                serverCounts.put(server.toLowerCase(Locale.ROOT), Math.max(0, count));
            }
        } catch (IOException ignored) {
            // Ignore malformed or unrelated BungeeCord responses.
        }
    }
}
