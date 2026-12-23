package com.fracturedsmp.core.backup;

import com.fracturedsmp.core.ui.GuiTheme;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class BackupService {
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.systemDefault());

    private final Plugin plugin;
    private BukkitTask scheduledTask;

    public BackupService(Plugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        if (!plugin.getConfig().getBoolean("backups.enabled", true)) return;
        long hours = Math.max(1L, plugin.getConfig().getLong("backups.interval-hours", 6L));
        long ticks = hours * 72_000L;
        scheduledTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, () -> runSnapshotAsync(null), ticks, ticks);
    }

    public void stop() {
        if (scheduledTask != null) { scheduledTask.cancel(); scheduledTask = null; }
    }

    public void runSnapshotAsync(Consumer<String> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            File backupDir = new File(plugin.getDataFolder(), "backups");
            if (!backupDir.exists()) backupDir.mkdirs();

            String filename = "fractured-snapshot-" + FMT.format(Instant.now()) + ".zip";
            File target = new File(backupDir, filename);
            int count = 0;

            try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(target))) {
                File[] dataFiles = plugin.getDataFolder().listFiles();
                if (dataFiles != null) {
                    for (File f : dataFiles) {
                        if (f.isFile() && (f.getName().endsWith(".yml") || f.getName().endsWith(".db") || f.getName().endsWith(".sqlite"))) {
                            addFileToZip(zos, f, f.getName());
                            count++;
                        }
                    }
                }
            } catch (IOException e) {
                String err = "Backup failed: " + e.getMessage();
                plugin.getLogger().warning(err);
                if (callback != null) Bukkit.getScheduler().runTask(plugin, () -> callback.accept(GuiTheme.DANGER + err));
                return;
            }

            pruneOldSnapshots(backupDir);
            String msg = GuiTheme.SUCCESS + "✔ Backup saved: <white>" + filename + GuiTheme.MUTED + " (" + count + " files, " + (target.length() / 1024) + " KB)";
            plugin.getLogger().info("Completed async snapshot backup: " + filename);
            if (callback != null) Bukkit.getScheduler().runTask(plugin, () -> callback.accept(msg));
        });
    }

    private void pruneOldSnapshots(File backupDir) {
        int keep = Math.clamp(plugin.getConfig().getInt("backups.keep-snapshots", 6), 2, 30);
        File[] zips = backupDir.listFiles((dir, name) -> name.startsWith("fractured-snapshot-") && name.endsWith(".zip"));
        if (zips == null || zips.length <= keep) return;
        Arrays.sort(zips, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = keep; i < zips.length; i++) {
            zips[i].delete();
        }
    }

    private static void addFileToZip(ZipOutputStream zos, File file, String entryName) throws IOException {
        zos.putNextEntry(new ZipEntry(entryName));
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = fis.read(buf)) > 0) zos.write(buf, 0, len);
        }
        zos.closeEntry();
    }
}
