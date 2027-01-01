package dev.EfraGroup.formulaRacing.Database;

import dev.EfraGroup.formulaRacing.FileManager;
import dev.EfraGroup.formulaRacing.FormulaRacing;
import dev.EfraGroup.formulaRacing.Heat.Heats;
import dev.EfraGroup.formulaRacing.Heat.TeamHeatEntry;
import dev.EfraGroup.formulaRacing.Heat.GimmickConfig;
import dev.EfraGroup.formulaRacing.team.Team;
import dev.EfraGroup.formulaRacing.Utils.DiscordUtils;
import dev.EfraGroup.formulaRacing.Utils.ItemComponentParser;
import dev.EfraGroup.formulaRacing.Utils.MinecraftVersion;
import dev.EfraGroup.formulaRacing.Utils.TimerUtils;
import dev.EfraGroup.formulaRacing.Utils.WorldEditSelect;
import dev.EfraGroup.formulaRacing.TimeTrial.Timing.OfficialTime;
import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import dev.EfraGroup.formulaRacing.Utils.SchedulerHelper;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;

import dev.EfraGroup.formulaRacing.Database.DatabaseManager.DatabaseType;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.TrackIconData;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.PlayerTime;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.HeatGimmickRow;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.TrackData;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.RegionData;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.TrackRecord;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.BoatUtilsVanillaValues;
import dev.EfraGroup.formulaRacing.Database.DatabaseManager.PitStopData;

final class PlayerRepository {
    private final DatabaseManager db;

    PlayerRepository(DatabaseManager db) {
        this.db = db;
    }

    String resolvePlatform(UUID playerUUID, String playerName) {
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Floodgate")
                    || Bukkit.getPluginManager().isPluginEnabled("floodgate")) {
                if (org.geysermc.floodgate.api.FloodgateApi.getInstance().isFloodgatePlayer(playerUUID)) {
                    return "BEDROCK";
                }
                return "JAVA";
            }
        } catch (NoClassDefFoundError | Exception ignored) {
        }
        return (playerName != null && (playerName.startsWith("*") || playerName.startsWith("."))) ? "BEDROCK" : "JAVA";
    }

    public String getPlayerLanguage(UUID uuid) {
        if (db.languageCache.containsKey(uuid)) {
            return db.languageCache.get(uuid);
        }

        String sql = "SELECT lang FROM fr_players WHERE uuid = ?";
        String lang = "en_US";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String dbLang = rs.getString("lang");
                        if (dbLang != null && !dbLang.isEmpty()) {
                            lang = dbLang;
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.languageCache.put(uuid, lang);
        return lang;
    }

    public void setPlayerLanguage(UUID uuid, String lang) {
        String sql = "UPDATE fr_players SET lang = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, lang);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
                db.languageCache.put(uuid, lang);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public String getPlayerColor1(UUID uuid) {
        return db.playerColor1Cache.computeIfAbsent(uuid, id -> {
            String sql = "SELECT color1 FROM fr_players WHERE uuid = ?";
            try {
                Connection conn = db.getOrConnect();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, id.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            String color = rs.getString("color1");
                            return (color != null && !color.isEmpty())
                                ? color
                                : "#7bf200";
                        }
                    }
                }
            } catch (SQLException e) {
                db.handleSqlError(e);
            }
            return "#7bf200";
        });
    }

    public void setPlayerColor1(UUID uuid, String hex) {
        String sql = "UPDATE fr_players SET color1 = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, hex);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
                db.playerColor1Cache.put(uuid, hex);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public String getPlayerColor2(UUID uuid) {
        return db.playerColor2Cache.computeIfAbsent(uuid, id -> {
            String sql = "SELECT color2 FROM fr_players WHERE uuid = ?";
            try {
                Connection conn = db.getOrConnect();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, id.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            String color = rs.getString("color2");
                            return (color != null && !color.isEmpty())
                                ? color
                                : "#FFFFFF";
                        }
                    }
                }
            } catch (SQLException e) {
                db.handleSqlError(e);
            }
            return "#FFFFFF";
        });
    }

    public void migrateNullPlayerColors() {
        String sql =
            "UPDATE fr_players SET color1 = '#7bf200' WHERE color1 IS NULL OR color1 = ''";
        String sql2 =
            "UPDATE fr_players SET color2 = '#FFFFFF' WHERE color2 IS NULL OR color2 = ''";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps1 = conn.prepareStatement(sql)) {
                int updated1 = ps1.executeUpdate();
                if (updated1 > 0) {
                    db.plugin
                        .getDebugManager()
                        .logDatabaseOperation(
                            "[MIGRATION] Set default color1 for " +
                                updated1 +
                                " players"
                        );
                }
            }
            try (PreparedStatement ps2 = conn.prepareStatement(sql2)) {
                int updated2 = ps2.executeUpdate();
                if (updated2 > 0) {
                    db.plugin
                        .getDebugManager()
                        .logDatabaseOperation(
                            "[MIGRATION] Set default color2 for " +
                                updated2 +
                                " players"
                        );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRATION] Color migration failed: " + e.getMessage()
                );
        }
    }

    public void setPlayerColor2(UUID uuid, String hex) {
        String sql = "UPDATE fr_players SET color2 = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, hex);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
                db.playerColor2Cache.put(uuid, hex);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    /* =======================================================
           MÉTODOS DE DUELOS, BOAT TYPE E PLACAR
======================================================= */

    public void setPlayerBoatType(UUID uuid, int boatId) {
        String sqlInsert =
            "INSERT INTO fr_players (uuid, displayName, baseBoat) VALUES (?, ?, ?) " +
            "ON CONFLICT(uuid) DO UPDATE SET baseBoat = excluded.baseBoat";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sqlInsert)) {
                ps.setString(1, uuid.toString());
                String name =
                    Bukkit.getPlayer(uuid) != null
                        ? Bukkit.getPlayer(uuid).getName()
                        : "Unknown";
                ps.setString(2, name);
                ps.setInt(3, boatId);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public boolean playerExists(UUID uuid) {
        // Initial debug

        String sql = "SELECT 1 FROM fr_players WHERE uuid = ?";

        try {
            Connection conn = db.getOrConnect();

            // Connection debug
            if (conn == null || conn.isClosed()) {
                return false;
            }

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());

                try (ResultSet rs = ps.executeQuery()) {
                    boolean exists = rs.next();
                    return exists;
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }

    /**
     * Define o heat selecionado por um jogador.
     * @param uuid UUID do jogador.
     * @param heatId ID do heat (null para deselecionar).
     */

    public void setSelectedHeat(UUID uuid, Integer heatId) {
        String sql = "UPDATE fr_players SET selectedHeat = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                if (heatId == null) {
                    ps.setNull(1, Types.INTEGER);
                } else {
                    ps.setInt(1, heatId);
                }
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao definir heat selecionado para " +
                        uuid +
                        ": " +
                        e.getMessage()
                );
        }
    }

    /**
     * Retorna o ID do heat selecionado pelo jogador.
     * @param uuid UUID do jogador.
     * @return Optional com o ID do heat, ou vazio se nenhum selecionado.
     */

    public Optional<Integer> getPlayerSelectedHeat(UUID uuid) {
        String sql = "SELECT selectedHeat FROM fr_players WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        int id = rs.getInt("selectedHeat");
                        if (!rs.wasNull()) {
                            return Optional.of(id);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return Optional.empty();
    }

    public int getPlayerBoatType(UUID playerUUID) {
        String sql = "SELECT baseBoat FROM fr_players WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getInt("baseBoat");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return 1; // Oak Boat default
    }

    public boolean getTimeTrialScoreboard(UUID playerUUID) {
        if (playerUUID == null) return true;
        if (db.ttScoreboardCache.containsKey(playerUUID)) {
            return db.ttScoreboardCache.get(playerUUID);
        }

        synchronized (db) {
            // Double check
            if (db.ttScoreboardCache.containsKey(playerUUID)) {
                return db.ttScoreboardCache.get(playerUUID);
            }

            String sql =
                "SELECT timetrialScoreboard FROM fr_players WHERE uuid = ?";
            try {
                Connection conn = db.getOrConnect();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, playerUUID.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            boolean value =
                                rs.getInt("timetrialScoreboard") == 1;
                            db.ttScoreboardCache.put(playerUUID, value);
                            return value;
                        }
                    }
                }
            } catch (SQLException e) {
                db.handleSqlError(e);
            }
        }
        return true; // Enabled by default
    }

    /* =======================================================
           MÉTODOS DE JOGADORES E CHECKPOINTS
======================================================= */

    public boolean setTimeTrialScoreboard(
        UUID playerUUID,
        boolean value
    ) {
        String sql =
            "UPDATE fr_players SET timetrialScoreboard = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, value ? 1 : 0);
                ps.setString(2, playerUUID.toString());
                boolean success = ps.executeUpdate() > 0;
                if (success) {
                    db.ttScoreboardCache.put(playerUUID, value);
                }
                return success;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean insertPlayer(UUID uuid, String displayName) {
        String sql = """
            INSERT INTO fr_players (
                uuid, displayName, color1, color2, baseBoat, timetrial, timetrialScoreboard,
                announceCheckpoint, announceLap, compactScoreboard, music,
                animation, horn, hat, boots, lastKnownTrackz, lonelyMode
            ) VALUES (?, ?, '#7bf200', '#FFFFFF', 1, 1, 1, 1, 1, 0, 1, 1, 1, 1, 1, NULL, 0)
            ON CONFLICT(uuid) DO UPDATE SET displayName = excluded.displayName
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, displayName);
                ps.executeUpdate();
                return true;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Busca o UUID de um jogador pelo nome (case-insensitive)
     * Útil para comandos que aceitam jogadores offline
     * @param playerName Nome do jogador
     * @return UUID do jogador ou null se não encontrado
     */

    public UUID getPlayerUUIDByName(String playerName) {
        String sql =
            "SELECT uuid FROM fr_players WHERE LOWER(displayName) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String uuidString = rs.getString("uuid");
                        return UUID.fromString(uuidString);
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean getTimeTrialEnabled(UUID playerUUID) {
        if (db.ttEnabledCache.containsKey(playerUUID)) {
            return db.ttEnabledCache.get(playerUUID);
        }

        String sql = "SELECT timetrial FROM fr_players WHERE uuid = ?";
        boolean enabled = true; // default

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        enabled = rs.getInt("timetrial") == 1;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.ttEnabledCache.put(playerUUID, enabled);
        return enabled;
    }

    /**
     * Desliga o time trial de um jogador temporariamente (duelo, practice de
     * corrida) guardando o valor anterior, para que restoreTimeTrialFlag()
     * devolva a preferência real dele em vez de deixar o flag persistido em 0.
     * Chamar de novo enquanto já está suspenso não sobrescreve o valor salvo.
     */

    public void suspendTimeTrialFlag(UUID playerUUID) {
        if (db.suspendedTimeTrialFlag.containsKey(playerUUID)) {
            return;
        }
        db.suspendedTimeTrialFlag.put(playerUUID, db.getTimeTrialEnabled(playerUUID));
        db.setTimeTrialEnabled(playerUUID, false);
    }

    /**
     * Devolve o flag de time trial ao valor que o jogador tinha antes de
     * suspendTimeTrialFlag(). Não faz nada se o jogador não estiver suspenso.
     */

    public void restoreTimeTrialFlag(UUID playerUUID) {
        Boolean previous = db.suspendedTimeTrialFlag.remove(playerUUID);
        if (previous == null) {
            return;
        }
        db.setTimeTrialEnabled(playerUUID, previous);
    }

    public boolean isTimeTrialFlagSuspended(UUID playerUUID) {
        return db.suspendedTimeTrialFlag.containsKey(playerUUID);
    }

    public void setTimeTrialEnabled(
        UUID playerUUID,
        boolean enabled
    ) {
        String sql = "UPDATE fr_players SET timetrial = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, enabled ? 1 : 0);
                ps.setString(2, playerUUID.toString());
                ps.executeUpdate();
                db.ttEnabledCache.put(playerUUID, enabled);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public boolean getPlayerCompactMode(UUID uuid) {
        if (db.compactScoreboardCache.containsKey(uuid)) {
            return db.compactScoreboardCache.get(uuid);
        }

        String sql = "SELECT compactScoreboard FROM fr_players WHERE uuid = ?";
        boolean compact = false;

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        compact = rs.getInt("compactScoreboard") == 1;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.compactScoreboardCache.put(uuid, compact);
        return compact;
    }

    public void setPlayerCompactMode(UUID uuid, boolean compact) {
        String sql =
            "UPDATE fr_players SET compactScoreboard = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, compact ? 1 : 0);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
                db.compactScoreboardCache.put(uuid, compact);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public boolean getRaceProgressBar(UUID uuid) {
        if (uuid == null) return true;
        if (db.raceProgressBarCache.containsKey(uuid)) {
            return db.raceProgressBarCache.get(uuid);
        }

        String sql = "SELECT raceProgressBar FROM fr_players WHERE uuid = ?";
        boolean value = true;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        value = rs.getInt("raceProgressBar") == 1;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.raceProgressBarCache.put(uuid, value);
        return value;
    }

    public void setRaceProgressBar(UUID uuid, boolean value) {
        String sql =
            "UPDATE fr_players SET raceProgressBar = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, value ? 1 : 0);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
                db.raceProgressBarCache.put(uuid, value);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public void clearPlayerCaches(UUID playerUUID) {
        if (playerUUID == null) return;
        db.languageCache.remove(playerUUID);
        db.playerColor1Cache.remove(playerUUID);
        db.playerColor2Cache.remove(playerUUID);
        db.ttScoreboardCache.remove(playerUUID);
        db.ttEnabledCache.remove(playerUUID);
        db.compactScoreboardCache.remove(playerUUID);
        db.raceProgressBarCache.remove(playerUUID);
    }

    public void setLonelyModePlayer(
        UUID uuid,
        boolean lonelyMode
    ) {
        String sql = "UPDATE fr_players SET lonelyMode = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setBoolean(1, lonelyMode);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public boolean getLonelyModePlayer(UUID uuid) {
        String sql = "SELECT lonelyMode FROM fr_players WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("lonelyMode");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }

    public void setSelectedEvent(UUID uuid, String eventName) {
        String sql = "UPDATE fr_players SET selectedEvent = ? WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, eventName);
                ps.setString(2, uuid.toString());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro ao definir selectedEvent: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    public Optional<
        dev.EfraGroup.formulaRacing.Event.Events
    > getPlayerSelectedEvent(UUID playerUUID) {
        String sql = "SELECT selected_event_id FROM fr_players WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        int eventId = rs.getInt("selected_event_id");
                        if (rs.wasNull() || eventId == 0) {
                            return Optional.empty();
                        }

                        // ✅ CRITICAL: Fetch event from RaceEventManager (memory) instead of reloading from database
                        // This ensures we always return the SAME event instance with the same Round and Heat objects
                        if (db.plugin.getRaceEventManager() != null) {
                            Optional<
                                dev.EfraGroup.formulaRacing.Event.Events
                            > eventOpt = db.plugin
                                .getRaceEventManager()
                                .getEventById(eventId);
                            if (eventOpt.isPresent()) {
                                db.plugin
                                    .getDebugManager()
                                    .logDatabaseOperation(
                                        "[DB DEBUG] Evento encontrado na memória: " +
                                            eventOpt.get().getDisplayName() +
                                            " (EventObj: " +
                                            System.identityHashCode(
                                                eventOpt.get()
                                            ) +
                                            ")"
                                    );
                                return eventOpt;
                            }
                        }

                        // Fallback: If not found in memory, load from database (shouldn't happen normally)
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[DB DEBUG] Evento ID " +
                                    eventId +
                                    " não encontrado na memória, carregando do banco..."
                            );
                        dev.EfraGroup.formulaRacing.Database.EventsDatabaseManager eventsDb =
                            new dev.EfraGroup.formulaRacing.Database.EventsDatabaseManager(
                                db,
                                db.plugin
                            );
                        return Optional.ofNullable(eventsDb.loadEvent(eventId));
                    }
                }
            }
        } catch (SQLException e) {
            // If the column doesn't exist, add it
            if (
                e.getMessage().contains("no such column") ||
                e.getMessage().contains("selected_event_id")
            ) {
                try {
                    Connection conn = db.getOrConnect();
                    try (
                        PreparedStatement ps = conn.prepareStatement(
                            "ALTER TABLE fr_players ADD COLUMN selected_event_id INTEGER DEFAULT NULL"
                        )
                    ) {
                        ps.executeUpdate();
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[FormulaRacing] Coluna selected_event_id adicionada à tabela fr_players"
                            );
                    }
                } catch (SQLException ex) {
                    db.handleSqlError(ex);
                }
            } else {
                db.handleSqlError(e);
            }
        }

        // ✅ NEW: Fallback for active Quick Race
        // If the player does not have a selected event in the database, but is participating in a Quick Race
        // or is an admin and there is an active Quick Race, we return the Quick Race as context.
        if (
            db.plugin.getQuickRaceManager() != null &&
            db.plugin.getQuickRaceManager().isQuickRaceActive()
        ) {
            Optional<dev.EfraGroup.formulaRacing.Event.Events> quickEvent =
                db.plugin.getQuickRaceManager().getCurrentQuickRace();
            if (quickEvent.isPresent()) {
                dev.EfraGroup.formulaRacing.Heat.Heats heat = db.plugin
                    .getQuickRaceManager()
                    .getCurrentHeat()
                    .orElse(null);
                if (heat != null) {
                    // Player is a driver in the race
                    if (heat.getDriver(playerUUID) != null) {
                        return quickEvent;
                    }

                    // Player is an admin (can manage the active race)
                    org.bukkit.entity.Player player =
                        org.bukkit.Bukkit.getPlayer(playerUUID);
                    if (
                        player != null &&
                        player.hasPermission("formularacing.event.admin")
                    ) {
                        return quickEvent;
                    }
                }
            }
        }

        return Optional.empty();
    }

    /**
     * Define o evento selecionado por um jogador
     */

    public void setPlayerSelectedEvent(
        UUID playerUUID,
        dev.EfraGroup.formulaRacing.Event.Events event
    ) {
        String sql = """
            INSERT INTO fr_players (uuid, displayName, selected_event_id)
            VALUES (?, ?, ?)
            ON CONFLICT(uuid) DO UPDATE SET selected_event_id = excluded.selected_event_id
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                org.bukkit.entity.Player online = org.bukkit.Bukkit.getPlayer(
                    playerUUID
                );
                ps.setString(
                    2,
                    online != null ? online.getName() : playerUUID.toString()
                );
                ps.setInt(3, event.getId());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            // If the column doesn't exist, add it and try again
            if (
                e.getMessage().contains("no such column") ||
                e.getMessage().contains("selected_event_id")
            ) {
                try {
                    Connection conn = db.getOrConnect();
                    try (
                        PreparedStatement ps = conn.prepareStatement(
                            "ALTER TABLE fr_players ADD COLUMN selected_event_id INTEGER DEFAULT NULL"
                        )
                    ) {
                        ps.executeUpdate();
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[FormulaRacing] Coluna selected_event_id adicionada à tabela fr_players"
                            );
                    }
                    // Try again
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, playerUUID.toString());
                        org.bukkit.entity.Player online =
                            org.bukkit.Bukkit.getPlayer(playerUUID);
                        ps.setString(
                            2,
                            online != null
                                ? online.getName()
                                : playerUUID.toString()
                        );
                        ps.setInt(3, event.getId());
                        ps.executeUpdate();
                    }
                } catch (SQLException ex) {
                    db.handleSqlError(ex);
                }
            } else {
                db.handleSqlError(e);
            }
        }
    }

    /**
     * Limpa o evento selecionado de um jogador
     */

    public void clearPlayerSelectedEvent(UUID playerUUID) {
        String sql =
            "UPDATE fr_players SET selected_event_id = NULL WHERE uuid = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            // If the column doesn't exist, do nothing
            if (
                !e.getMessage().contains("no such column") &&
                !e.getMessage().contains("selected_event_id")
            ) {
                db.handleSqlError(e);
            }
        }
    }

    /**
     * Limpa todos os eventos selecionados (útil para manutenção)
     */

    public void clearAllPlayerSelectedEvents() {
        String sql = "UPDATE fr_players SET selected_event_id = NULL";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int updated = ps.executeUpdate();
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[FormulaRacing] Limpou eventos selecionados de " +
                            updated +
                            " jogadores"
                    );
            }
        } catch (SQLException e) {
            // If the column doesn't exist, do nothing
            if (
                !e.getMessage().contains("no such column") &&
                !e.getMessage().contains("selected_event_id")
            ) {
                db.handleSqlError(e);
            }
        }
    }
}
