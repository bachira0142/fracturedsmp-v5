package com.fracturedsmp.core.integrations;

import com.fracturedsmp.core.compat.OptionalPluginBridge;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Zero-bloat Java 21 HttpClient Discord Webhook Embeds + DiscordSRV relay bridge.
 */
public final class DiscordBridge {
    public enum Channel { EVENTS, DONATIONS, STAFF, CLIPS }

    private final Plugin plugin;
    private final OptionalPluginBridge bridge;
    private final HttpClient http;
    private File cfgFile;
    private YamlConfiguration cfg;

    public DiscordBridge(Plugin plugin, OptionalPluginBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    public void reload() {
        this.cfgFile = new File(plugin.getDataFolder(), "discord.yml");
        if (!cfgFile.exists()) plugin.saveResource("discord.yml", false);
        this.cfg = YamlConfiguration.loadConfiguration(cfgFile);
    }

    public void sendEmbed(Channel channel, String title, String description, int decimalColor) {
        if (cfg == null || !cfg.getBoolean("discord.enabled", true)) return;

        // 1. Async Discord Webhook embed
        String url = cfg.getString("discord.webhooks." + channel.name().toLowerCase(), "");
        if (url != null && url.startsWith("https://")) {
            String serverName = cfg.getString("discord.server-name", "FracturedSMP");
            String payload = buildEmbedJson(serverName, title, description, decimalColor);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(6))
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            http.sendAsync(req, HttpResponse.BodyHandlers.discarding());
        }

        // 2. Optional DiscordSRV main-channel relay for public events & donations
        if (channel != Channel.STAFF && channel != Channel.CLIPS && cfg.getBoolean("discord.use-discordsrv-relay", true) && bridge.isHooked("DiscordSRV")) {
            relayToDiscordSrv("**" + title + "** — " + description);
        }
    }


    /** Sends an urgent @Staff role ping + embed to the staff webhook (e.g., MSPT > 45ms for 30s). */
    public void sendStaffAlertWithPing(String title, String description, int decimalColor) {
        if (cfg == null || !cfg.getBoolean("discord.enabled", true)) return;
        String url = cfg.getString("discord.webhooks.staff", "");
        if (url == null || !url.startsWith("https://")) return;
        String roleId = cfg.getString("discord.staff-role-id", "").trim();
        String mention = roleId.matches("\\d+") ? "<@&" + roleId + "> " : "";
        String serverName = cfg.getString("discord.server-name", "FracturedSMP");
        String payload = "{\"username\":\"" + escapeJson(serverName) + "\","
                + "\"content\":\"" + escapeJson(mention + "⚠ Server Health Alert") + "\","
                + "\"embeds\":[{\"title\":\"" + escapeJson(title) + "\","
                + "\"description\":\"" + escapeJson(description) + "\","
                + "\"color\":" + decimalColor + "}]}";
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(6))
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
        http.sendAsync(req, HttpResponse.BodyHandlers.discarding());
    }

    /** Auto-edits a single live Server Health embed via PATCH (or creates & saves message ID on first run). */
    public void upsertLiveHealthEmbed(String title, String description, int decimalColor) {
        if (cfg == null || !cfg.getBoolean("discord.enabled", true)) return;
        String url = cfg.getString("discord.webhooks.health", "");
        if (url == null || !url.startsWith("https://")) return;

        String serverName = cfg.getString("discord.server-name", "FracturedSMP");
        String payload = buildEmbedJson(serverName, title, description, decimalColor);
        String msgId = cfg.getString("discord.health-message-id", "").trim();

        if (!msgId.isEmpty() && msgId.matches("\\d+")) {
            String patchUrl = (url.endsWith("/") ? url.substring(0, url.length() - 1) : url) + "/messages/" + msgId;
            HttpRequest patch = HttpRequest.newBuilder()
                    .uri(URI.create(patchUrl))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(6))
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            http.sendAsync(patch, HttpResponse.BodyHandlers.ofString()).thenAccept(resp -> {
                if (resp.statusCode() == 404) {
                    cfg.set("discord.health-message-id", "");
                    saveCfg();
                }
            });
        } else {
            String postUrl = url + (url.contains("?") ? "&wait=true" : "?wait=true");
            HttpRequest post = HttpRequest.newBuilder()
                    .uri(URI.create(postUrl))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(6))
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            http.sendAsync(post, HttpResponse.BodyHandlers.ofString()).thenAccept(resp -> {
                if (resp.statusCode() >= 200 && resp.statusCode() < 300 && resp.body() != null) {
                    Matcher m = Pattern.compile("\"id\"\\s*:\\s*\"(\\d+)\"").matcher(resp.body());
                    if (m.find()) {
                        cfg.set("discord.health-message-id", m.group(1));
                        saveCfg();
                    }
                }
            });
        }
    }

    private void saveCfg() {
        try { if (cfg != null && cfgFile != null) cfg.save(cfgFile); } catch (IOException ignored) {}
    }

    private void relayToDiscordSrv(String plainMarkdown) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Class<?> srvClass = Class.forName("github.scarsz.discordsrv.DiscordSRV");
                Object srv = srvClass.getMethod("getPlugin").invoke(null);
                Object mainChannel = srvClass.getMethod("getMainTextChannel").invoke(srv);
                if (mainChannel != null) {
                    Method send = mainChannel.getClass().getMethod("sendMessage", CharSequence.class);
                    Object action = send.invoke(mainChannel, plainMarkdown);
                    if (action != null) action.getClass().getMethod("queue").invoke(action);
                }
            } catch (Throwable ignored) {}
        });
    }

    public static String buildEmbedJson(String author, String title, String description, int color) {
        return "{\"username\":\"" + escapeJson(author) + "\","
                + "\"embeds\":[{\"title\":\"" + escapeJson(title) + "\","
                + "\"description\":\"" + escapeJson(description) + "\","
                + "\"color\":" + color + "}]}";
    }

    public static String escapeJson(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(' ');
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }
}
