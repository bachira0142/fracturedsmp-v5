package com.fracturedsmp.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

public final class DatabaseManager {
    private final Plugin plugin;
    private HikariDataSource dataSource;
    private boolean mysql;

    public DatabaseManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void init() {
        FileConfiguration cfg = plugin.getConfig();
        String type = cfg.getString("storage.type", "sqlite").toLowerCase();
        this.mysql = type.equals("mysql");

        HikariConfig hc = new HikariConfig();
        if (mysql) {
            String host = cfg.getString("storage.mysql.host", "127.0.0.1");
            int port = cfg.getInt("storage.mysql.port", 3306);
            String db = cfg.getString("storage.mysql.database", "fracturedsmp");
            boolean ssl = cfg.getBoolean("storage.mysql.use-ssl", false);
            hc.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + db + "?useSSL=" + ssl + "&allowPublicKeyRetrieval=true&autoReconnect=true");
            hc.setUsername(cfg.getString("storage.mysql.username", "root"));
            hc.setPassword(cfg.getString("storage.mysql.password", ""));
            hc.setMaximumPoolSize(cfg.getInt("storage.mysql.pool-size", 10));
        } else {
            File dbFile = new File(plugin.getDataFolder(), cfg.getString("storage.sqlite.file", "fracturedsmp_omega.db"));
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            hc.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
            hc.setMaximumPoolSize(4);
            hc.setConnectionTestQuery("SELECT 1");
        }
        hc.setPoolName("FracturedSMP-Pool");
        this.dataSource = new HikariDataSource(hc);
        createSchema();
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    public boolean isMysql() {
        return mysql;
    }

    public boolean isHealthy() {
        try (Connection c = getConnection()) {
            return c != null && !c.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    public String storageLabel() {
        return mysql ? "MySQL (HikariCP)" : "SQLite (HikariCP)";
    }

    private void createSchema() {
        String autoInc = mysql ? "BIGINT AUTO_INCREMENT PRIMARY KEY" : "INTEGER PRIMARY KEY AUTOINCREMENT";
        String[] statements = {
                "CREATE TABLE IF NOT EXISTS balances (uuid VARCHAR(36) PRIMARY KEY, name VARCHAR(32), balance_cents BIGINT NOT NULL, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS ledger (id " + autoInc + ", uuid VARCHAR(36) NOT NULL, actor_name VARCHAR(32) NOT NULL, delta_cents BIGINT NOT NULL, reason VARCHAR(128) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS audit_logs (id " + autoInc + ", actor_name VARCHAR(32) NOT NULL, category VARCHAR(32) NOT NULL, details VARCHAR(255) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS dynamic_market (item_key VARCHAR(64) PRIMARY KEY, multiplier DOUBLE NOT NULL, net_volume BIGINT NOT NULL, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS auctions (id " + autoInc + ", seller_uuid VARCHAR(36) NOT NULL, seller_name VARCHAR(32) NOT NULL, item_b64 TEXT NOT NULL, buyout_cents BIGINT NOT NULL, current_bid_cents BIGINT NOT NULL, highest_bidder_uuid VARCHAR(36), highest_bidder_name VARCHAR(32), created_at BIGINT NOT NULL, expires_at BIGINT NOT NULL, active BOOLEAN NOT NULL)",
                "CREATE TABLE IF NOT EXISTS orders (id " + autoInc + ", buyer_uuid VARCHAR(36) NOT NULL, buyer_name VARCHAR(32) NOT NULL, material VARCHAR(64) NOT NULL, remaining INT NOT NULL, unit_price_cents BIGINT NOT NULL, created_at BIGINT NOT NULL, active BOOLEAN NOT NULL)",
                "CREATE TABLE IF NOT EXISTS bounties (target_uuid VARCHAR(36) PRIMARY KEY, target_name VARCHAR(32) NOT NULL, amount_cents BIGINT NOT NULL, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS mailbox (id " + autoInc + ", owner_uuid VARCHAR(36) NOT NULL, item_b64 TEXT NOT NULL, reason VARCHAR(128) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS teams (name VARCHAR(32) PRIMARY KEY, leader_uuid VARCHAR(36) NOT NULL, bank_cents BIGINT NOT NULL, last_withdraw_at BIGINT NOT NULL, slots_level INT NOT NULL DEFAULT 0, homes_level INT NOT NULL DEFAULT 0, haste_level INT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS team_members (uuid VARCHAR(36) PRIMARY KEY, team_name VARCHAR(32) NOT NULL, role VARCHAR(16) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS team_bank_logs (id " + autoInc + ", team_name VARCHAR(32) NOT NULL, actor_name VARCHAR(32) NOT NULL, delta_cents BIGINT NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS team_locations (team_name VARCHAR(32) NOT NULL, loc_type VARCHAR(16) NOT NULL, loc_name VARCHAR(32) NOT NULL, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, PRIMARY KEY (team_name, loc_type, loc_name))",
                "CREATE TABLE IF NOT EXISTS player_homes (uuid VARCHAR(36) NOT NULL, home_name VARCHAR(32) NOT NULL, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, PRIMARY KEY (uuid, home_name))",
                "CREATE TABLE IF NOT EXISTS server_warps (warp_name VARCHAR(32) PRIMARY KEY, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, cost_cents BIGINT NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS player_settings (uuid VARCHAR(36) PRIMARY KEY, scoreboard BOOLEAN NOT NULL DEFAULT 1, sounds BOOLEAN NOT NULL DEFAULT 1, pms BOOLEAN NOT NULL DEFAULT 1, tpa BOOLEAN NOT NULL DEFAULT 1, auction_alerts BOOLEAN NOT NULL DEFAULT 1, ui_mode VARCHAR(16) NOT NULL DEFAULT 'DIALOG')",
                "CREATE TABLE IF NOT EXISTS player_cosmetics (uuid VARCHAR(36) PRIMARY KEY, active_tag VARCHAR(64), custom_tag VARCHAR(128), chat_color VARCHAR(32) NOT NULL DEFAULT 'default', unlocked_tags TEXT)",
                "CREATE TABLE IF NOT EXISTS zones (name VARCHAR(32) PRIMARY KEY, zone_type VARCHAR(16) NOT NULL, world VARCHAR(64) NOT NULL, center_x DOUBLE NOT NULL, center_z DOUBLE NOT NULL, radius DOUBLE NOT NULL)",
                "CREATE TABLE IF NOT EXISTS server_spawn (id INT PRIMARY KEY, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS npc_bindings (npc_id INT PRIMARY KEY, command_str VARCHAR(255) NOT NULL, run_as_console BOOLEAN NOT NULL DEFAULT 1)",
                "CREATE TABLE IF NOT EXISTS player_roles (uuid VARCHAR(36) PRIMARY KEY, role_id VARCHAR(32) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS kit_claims (uuid VARCHAR(36) NOT NULL, kit_id VARCHAR(32) NOT NULL, last_claimed BIGINT NOT NULL, PRIMARY KEY (uuid, kit_id))",
                "CREATE TABLE IF NOT EXISTS player_stats (uuid VARCHAR(36) PRIMARY KEY, kills INT NOT NULL DEFAULT 0, deaths INT NOT NULL DEFAULT 0, playtime_seconds BIGINT NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS deathbans (uuid VARCHAR(36) PRIMARY KEY, expires_at BIGINT NOT NULL, reason VARCHAR(128))",
                "CREATE TABLE IF NOT EXISTS faction_members (uuid VARCHAR(36) PRIMARY KEY, faction_id VARCHAR(32) NOT NULL, rank VARCHAR(16) NOT NULL, joined_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS faction_stats (faction_id VARCHAR(32) PRIMARY KEY, war_wins INT NOT NULL DEFAULT 0, war_kills INT NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS faction_allies (faction_a VARCHAR(32) NOT NULL, faction_b VARCHAR(32) NOT NULL, PRIMARY KEY (faction_a, faction_b))",
                "CREATE TABLE IF NOT EXISTS faction_rallies (faction_id VARCHAR(32) PRIMARY KEY, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS faction_spawns (faction_id VARCHAR(32) PRIMARY KEY, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS donation_logs (id " + autoInc + ", player_name VARCHAR(32) NOT NULL, amount DOUBLE NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS server_artifacts (artifact_id VARCHAR(32) PRIMARY KEY, holder_uuid VARCHAR(36), holder_name VARCHAR(32), active BOOLEAN NOT NULL, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_grace (uuid VARCHAR(36) PRIMARY KEY, expires_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS daily_rewards (uuid VARCHAR(36) PRIMARY KEY, streak INT NOT NULL DEFAULT 0, last_claimed BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS discord_rewards (uuid VARCHAR(36) PRIMARY KEY, claimed_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS stacked_spawners (loc_key VARCHAR(128) PRIMARY KEY, world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, entity_type VARCHAR(32) NOT NULL, stack_count INT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS referrals (referred_uuid VARCHAR(36) PRIMARY KEY, referred_name VARCHAR(32) NOT NULL, referrer_uuid VARCHAR(36) NOT NULL, referrer_name VARCHAR(32) NOT NULL, rewarded BOOLEAN NOT NULL DEFAULT 0, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS combat_log_kills (uuid VARCHAR(36) PRIMARY KEY, killer_name VARCHAR(32) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS duel_arenas (slot_name VARCHAR(16) PRIMARY KEY, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS server_kv (k VARCHAR(64) PRIMARY KEY, v VARCHAR(255) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_milestones (uuid VARCHAR(36) PRIMARY KEY, bounties_claimed INT NOT NULL DEFAULT 0, fracture_events_survived INT NOT NULL DEFAULT 0, dragon_egg_held BOOLEAN NOT NULL DEFAULT 0, ores_mined BIGINT NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS team_relations (team_a VARCHAR(32) NOT NULL, team_b VARCHAR(32) NOT NULL, relation VARCHAR(16) NOT NULL, PRIMARY KEY (team_a, team_b))",
                "CREATE TABLE IF NOT EXISTS player_mutes (uuid VARCHAR(36) PRIMARY KEY, player_name VARCHAR(32) NOT NULL, reason VARCHAR(128) NOT NULL, expires_at BIGINT NOT NULL, staff_name VARCHAR(32) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS economy_logs (id " + autoInc + ", actor_uuid VARCHAR(36) NOT NULL, actor_name VARCHAR(32) NOT NULL, target_uuid VARCHAR(36), target_name VARCHAR(32), tx_type VARCHAR(32) NOT NULL, amount_cents BIGINT NOT NULL, details VARCHAR(160) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS rules_accepted (uuid VARCHAR(36) PRIMARY KEY, accepted_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS patch_notes_seen (uuid VARCHAR(36) PRIMARY KEY, version VARCHAR(32) NOT NULL, gift_claimed BOOLEAN NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS ip_accounts (ip VARCHAR(64) NOT NULL, uuid VARCHAR(36) NOT NULL, player_name VARCHAR(32) NOT NULL, last_seen BIGINT NOT NULL, PRIMARY KEY (ip, uuid))",
                "CREATE TABLE IF NOT EXISTS ip_whitelist (entry VARCHAR(64) PRIMARY KEY, added_by VARCHAR(32) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_boosters (id " + autoInc + ", uuid VARCHAR(36) NOT NULL, booster_type VARCHAR(16) NOT NULL, duration_mins INT NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_nicks (uuid VARCHAR(36) PRIMARY KEY, nickname VARCHAR(32) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_retention (uuid VARCHAR(36) PRIMARY KEY, player_name VARCHAR(32) NOT NULL, first_join BIGINT NOT NULL, last_join BIGINT NOT NULL, total_playtime_sec BIGINT NOT NULL DEFAULT 0, returned_d3 BOOLEAN NOT NULL DEFAULT 0, returned_d7 BOOLEAN NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS team_vaults (team_name VARCHAR(32) PRIMARY KEY, contents_b64 TEXT NOT NULL, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS team_vault_logs (id " + autoInc + ", team_name VARCHAR(32) NOT NULL, actor_name VARCHAR(32) NOT NULL, action VARCHAR(16) NOT NULL, item_summary VARCHAR(96) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS loot_shrines (name VARCHAR(32) PRIMARY KEY, world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL, next_refill BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS offline_notifications (id " + autoInc + ", uuid VARCHAR(36) NOT NULL, message VARCHAR(255) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS fracture_pit_pads (loc_key VARCHAR(96) PRIMARY KEY, world VARCHAR(64) NOT NULL, x INT NOT NULL, y INT NOT NULL, z INT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_warps (name VARCHAR(24) PRIMARY KEY, owner_uuid VARCHAR(36) NOT NULL, owner_name VARCHAR(32) NOT NULL, description VARCHAR(80) NOT NULL, world VARCHAR(64) NOT NULL, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, visits INT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_auth (uuid VARCHAR(36) PRIMARY KEY, password_hash VARCHAR(128) NOT NULL, salt VARCHAR(64) NOT NULL, registered_at BIGINT NOT NULL, last_ip VARCHAR(64), last_login_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS areas (name VARCHAR(32) PRIMARY KEY, area_type VARCHAR(16) NOT NULL, world VARCHAR(64) NOT NULL, min_x INT NOT NULL, min_y INT NOT NULL, min_z INT NOT NULL, max_x INT NOT NULL, max_y INT NOT NULL, max_z INT NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_shards (uuid VARCHAR(36) PRIMARY KEY, name VARCHAR(32), shards BIGINT NOT NULL DEFAULT 0, updated_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS shards_ledger (id " + autoInc + ", uuid VARCHAR(36) NOT NULL, actor_name VARCHAR(32) NOT NULL, delta BIGINT NOT NULL, reason VARCHAR(128) NOT NULL, created_at BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS crate_locations (loc_key VARCHAR(128) PRIMARY KEY, crate_id VARCHAR(32) NOT NULL)",
                "CREATE TABLE IF NOT EXISTS player_crate_stats (uuid VARCHAR(36) PRIMARY KEY, opened_count INT NOT NULL DEFAULT 0)",
                "CREATE TABLE IF NOT EXISTS player_votes (uuid VARCHAR(36) PRIMARY KEY, player_name VARCHAR(32) NOT NULL, total_votes INT NOT NULL DEFAULT 0, streak INT NOT NULL DEFAULT 0, last_voted BIGINT NOT NULL)",
                "CREATE TABLE IF NOT EXISTS world_spawns (world_name VARCHAR(64) PRIMARY KEY, x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, yaw FLOAT NOT NULL, pitch FLOAT NOT NULL)"
        };

        try (Connection c = getConnection(); Statement st = c.createStatement()) {
            // Auto-migrate legacy v3 'orders' table if buyer_uuid column is missing
            try {
                st.executeQuery("SELECT buyer_uuid FROM orders LIMIT 1").close();
            } catch (SQLException missingCol) {
                try {
                    st.executeUpdate("ALTER TABLE orders RENAME TO orders_v3_legacy");
                    plugin.getLogger().warning("Migrated legacy v3 'orders' table to 'orders_v3_legacy' for FracturedSMP v4 compatibility.");
                } catch (SQLException ignored) {
                    // Table did not exist yet; CREATE TABLE below will create it cleanly.
                }
            }
            for (String sql : statements) {
                st.executeUpdate(sql);
            }
            try { st.executeUpdate("ALTER TABLE player_settings ADD COLUMN ui_mode VARCHAR(16) NOT NULL DEFAULT 'DIALOG'"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_cosmetics ADD COLUMN kill_effect VARCHAR(32) NOT NULL DEFAULT 'NONE'"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_cosmetics ADD COLUMN kill_msg VARCHAR(32) NOT NULL DEFAULT 'DEFAULT'"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_settings ADD COLUMN bossbars BOOLEAN NOT NULL DEFAULT 1"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_settings ADD COLUMN death_messages BOOLEAN NOT NULL DEFAULT 1"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_settings ADD COLUMN trade_requests BOOLEAN NOT NULL DEFAULT 1"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE player_settings ADD COLUMN particles BOOLEAN NOT NULL DEFAULT 1"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE teams ADD COLUMN clan_tag VARCHAR(8) NOT NULL DEFAULT ''"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE teams ADD COLUMN clan_desc VARCHAR(80) NOT NULL DEFAULT ''"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE teams ADD COLUMN clan_xp BIGINT NOT NULL DEFAULT 0"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE teams ADD COLUMN clan_level INT NOT NULL DEFAULT 1"); } catch (SQLException ignored) {}
            try { st.executeUpdate("ALTER TABLE teams ADD COLUMN clan_color VARCHAR(24) NOT NULL DEFAULT 'AQUA'"); } catch (SQLException ignored) {}
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to initialize database schema: " + e.getMessage());
        }
    }

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
