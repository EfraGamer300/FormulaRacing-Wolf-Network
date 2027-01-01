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

final class DuelRepository {
    private final DatabaseManager db;

    DuelRepository(DatabaseManager db) {
        this.db = db;
    }

    public Map<UUID, Long> getBestTimesForDuel(int duelId) {
        Map<UUID, Long> times = new HashMap<>();
        String sql =
            "SELECT playerName as player_uuid, MIN(time) as best_time FROM fr_timetrial_dueltimes WHERE duel_id = ? GROUP BY playerName";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, duelId);
                try (ResultSet rs = pstmt.executeQuery()) {
                    while (rs.next()) {
                        times.put(
                            UUID.fromString(rs.getString("player_uuid")),
                            rs.getLong("best_time")
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return times;
    }

    public int getplayerpositiononduel(int duelId, Player player) {
        // Note: getBestTimesForDuel is already synchronized, no extra lock needed here
        Map<UUID, Long> duelTimes = db.getBestTimesForDuel(duelId);
        if (duelTimes == null || duelTimes.isEmpty()) return 1;

        Long playerTime = duelTimes.get(player.getUniqueId());
        if (playerTime == null || playerTime == 0) return duelTimes.size();

        int position = 1;
        for (long time : duelTimes.values()) {
            if (time > 0 && time < playerTime) position++;
        }
        return position;
    }

    public void setDuelState(int duelId, String newState) {
        String sql = newState.equalsIgnoreCase("FINISHED")
            ? "UPDATE fr_timetrial_duels SET state = ?, finished_in = CURRENT_TIMESTAMP WHERE id = ?"
            : "UPDATE fr_timetrial_duels SET state = ? WHERE id = ?";

        SchedulerHelper.runAsync(db.plugin, () -> {
            synchronized (db) {
                // Synchronization even in async task
                try {
                    Connection conn = db.getOrConnect();
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, newState.toUpperCase());
                        ps.setInt(2, duelId);
                        ps.executeUpdate();
                    }
                } catch (SQLException e) {
                    db.handleSqlError(e);
                }
            }
        });
    }

    public boolean isPlayerInActiveDuel(UUID playerUUID) {
        String sql =
            "SELECT d.id FROM fr_timetrial_duel_players p " +
            "JOIN fr_timetrial_duels d ON p.duel_id = d.id " +
            "WHERE p.players LIKE ? AND d.state != 'FINISHED' LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, "%" + playerUUID.toString() + "%");
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public Map<String, Object> getEloRecord(UUID uuid) {
        Map<String, Object> row = new HashMap<>();
        row.put("elo", 1200);
        row.put("wins", 0);
        row.put("losses", 0);
        if (uuid == null) return row;
        String sql = "SELECT elo, wins, losses FROM fr_duel_elo WHERE uuid = ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    row.put("elo", rs.getInt("elo"));
                    row.put("wins", rs.getInt("wins"));
                    row.put("losses", rs.getInt("losses"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return row;
    }

    public int getElo(UUID uuid) {
        if (uuid == null) return 1200;
        String sql = "SELECT elo FROM fr_duel_elo WHERE uuid = ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("elo");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return 1200;
    }

    public void setElo(UUID uuid, int elo, boolean won) {
        if (uuid == null) return;
        String sql =
            "INSERT INTO fr_duel_elo (uuid, elo, wins, losses) VALUES (?, ?, ?, ?) " +
            "ON CONFLICT(uuid) DO UPDATE SET " +
            "elo = excluded.elo, " +
            "wins = wins + excluded.wins, " +
            "losses = losses + excluded.losses";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, elo);
            ps.setInt(3, won ? 1 : 0);
            ps.setInt(4, won ? 0 : 1);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public List<Map<String, Object>> getEloLeaderboard(int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        String sql =
            "SELECT uuid, elo, wins, losses FROM fr_duel_elo ORDER BY elo DESC LIMIT ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setInt(1, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("uuid", rs.getString("uuid"));
                    row.put("elo", rs.getInt("elo"));
                    row.put("wins", rs.getInt("wins"));
                    row.put("losses", rs.getInt("losses"));
                    result.add(row);
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return result;
    }

    public List<Map<String, Object>> getRecentDuelsForPlayer(String uuid, int limit) {
        List<Map<String, Object>> result = new ArrayList<>();
        String sql =
            "SELECT d.id, d.owner, d.trackNameWS, d.started_in, d.finished_in, d.laps, d.state, d.winner, p.players " +
            "FROM fr_timetrial_duels d LEFT JOIN fr_timetrial_duel_players p ON p.duel_id = d.id " +
            "WHERE d.owner = ? OR p.players LIKE ? ORDER BY d.id DESC LIMIT ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, uuid);
            ps.setString(2, "%" + uuid + "%");
            ps.setInt(3, Math.max(1, Math.min(limit, 100)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("id", rs.getInt("id"));
                    row.put("owner", rs.getString("owner"));
                    row.put("track", rs.getString("trackNameWS"));
                    row.put("started", String.valueOf(rs.getObject("started_in")));
                    Object finished = rs.getObject("finished_in");
                    row.put("finished", finished == null ? null : String.valueOf(finished));
                    row.put("laps", rs.getInt("laps"));
                    row.put("state", rs.getString("state"));
                    row.put("winner", rs.getString("winner"));
                    row.put("players", rs.getString("players"));
                    result.add(row);
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return result;
    }

    public List<Player> getPlayersInDuel(int duelId) {
        List<Player> players = new ArrayList<>();
        String sql =
            "SELECT players FROM fr_timetrial_duel_players WHERE duel_id = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, duelId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String uuidString = rs.getString("players");
                        if (uuidString != null && !uuidString.isEmpty()) {
                            String[] uuids = uuidString.split(",");
                            for (String uuidStr : uuids) {
                                try {
                                    Player p = Bukkit.getPlayer(
                                        UUID.fromString(uuidStr.trim())
                                    );
                                    if (p != null) players.add(p);
                                } catch (IllegalArgumentException ignored) {}
                            }
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "Erro ao buscar jogadores do duelo " +
                        duelId +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return players;
    }

    /* =======================================================
           MÉTODOS DE DUELO E BOAT UTILS
======================================================= */

    public void createDuel(
        Player owner,
        List<Player> participants,
        String trackNameWS,
        int laps,
        int timeLimit,
        boolean lonely
    ) {
        String sqlDuel =
            "INSERT INTO fr_timetrial_duels (owner, trackNameWS, laps, time_limit, lonely, state ) VALUES (?, ?, ?, ?, ?, 'STARTED')";
        String sqlPlayers =
            "INSERT INTO fr_timetrial_duel_players (duel_id, players) VALUES (?, ?)";

        String playersString = participants
            .stream()
            .map(p -> p.getUniqueId().toString())
            .reduce((a, b) -> a + "," + b)
            .orElse("");

        try {
            Connection conn = db.getOrConnect();
            // Transaction: Disable auto-commit
            conn.setAutoCommit(false);

            try (
                PreparedStatement psDuel = conn.prepareStatement(
                    sqlDuel,
                    Statement.RETURN_GENERATED_KEYS
                )
            ) {
                psDuel.setString(1, owner.getUniqueId().toString());
                psDuel.setString(2, trackNameWS);
                psDuel.setInt(3, laps);
                psDuel.setDouble(4, (double) timeLimit);
                psDuel.setBoolean(5, lonely);

                psDuel.executeUpdate();

                try (ResultSet rs = psDuel.getGeneratedKeys()) {
                    if (rs.next()) {
                        int duelId = rs.getInt(1);
                        try (
                            PreparedStatement psPlayers = conn.prepareStatement(
                                sqlPlayers
                            )
                        ) {
                            psPlayers.setInt(1, duelId);
                            psPlayers.setString(2, playersString);
                            psPlayers.executeUpdate();
                        }
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                if (conn != null) conn.rollback();
                throw e;
            } finally {
                if (conn != null && !conn.isClosed()) conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao registrar duelo: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    public List<UUID> getActivePlayersInDuel(int duelId) {
        List<UUID> activePlayers = new ArrayList<>();
        String sql =
            "SELECT players FROM fr_timetrial_duel_players WHERE duel_id = ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, duelId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String playersStr = rs.getString("players");
                        if (playersStr != null && !playersStr.isEmpty()) {
                            for (String s : playersStr.split(",")) {
                                activePlayers.add(UUID.fromString(s.trim()));
                            }
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "Erro ao buscar jogadores ativos no duelo " +
                        duelId +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return activePlayers;
    }

    public int getActiveDuelId(UUID uuid) {
        String uuidTarget = uuid.toString();

        // The query now checks if the UUID is at the start, middle (between commas) or end of the string
        // This prevents "uuid1" from being confused with "uuid10" (if the names were simple)
        String sqlFinal =
            "SELECT d.id FROM fr_timetrial_duel_players p " +
            "JOIN fr_timetrial_duels d ON p.duel_id = d.id " +
            "WHERE (p.players = ? " + // If it is the only UUID
            "OR p.players LIKE ? " + // If at the start: 'uuid,%'
            "OR p.players LIKE ? " + // If at the end: '%,uuid'
            "OR p.players LIKE ?) " + // If in the middle: '%,uuid,%'
            "AND d.state = 'STARTED' LIMIT 1";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sqlFinal)) {
                ps.setString(1, uuidTarget);
                ps.setString(2, uuidTarget + ",%");
                ps.setString(3, "%," + uuidTarget);
                ps.setString(4, "%," + uuidTarget + ",%");

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("id");
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "Falha ao buscar Duelo Ativo para " +
                        uuidTarget +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return -1;
    }

    public void setDuelStateWithWinner(
        int duelId,
        String state,
        UUID winnerUUID
    ) {
        String sql =
            "UPDATE fr_timetrial_duels SET state = ?, winner = ?, finished_in = CURRENT_TIMESTAMP WHERE id = ?";
        String winnerStr = winnerUUID.toString();

        SchedulerHelper.runAsync(db.plugin, () -> {
            synchronized (db) {
                try {
                    Connection conn = db.getOrConnect();
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, state);
                        ps.setString(2, winnerStr);
                        ps.setInt(3, duelId);
                        ps.executeUpdate();
                    }
                } catch (SQLException e) {
                    db.plugin
                        .getDebugManager()
                        .logDuelSystem(
                            "Erro ao definir estado do duelo " +
                                duelId +
                                " com vencedor " +
                                winnerStr +
                                ": " +
                                e.getMessage()
                        );
                    db.handleSqlError(e);
                }
            }
        });
    }

    public Object[] getPlayerBestTimeOnDuel(
        UUID uuid,
        int duelId
    ) {
        String sql =
            "SELECT time, checkpointsReached, finished FROM fr_timetrial_dueltimes " +
            "WHERE playerName = ? AND duel_id = ? " +
            "ORDER BY finished DESC, checkpointsReached DESC, time ASC LIMIT 1";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, uuid.toString());
                pstmt.setInt(2, duelId);

                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        return new Object[] {
                            rs.getDouble("time"),
                            rs.getInt("checkpointsReached"),
                            rs.getBoolean("finished"),
                        };
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao buscar Duel Time: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    /**
     * Salva o tempo de uma volta específica de um jogador no duelo.
     * Usado para registrar PB e histórico de voltas.
     */

    public void saveDuelLapTime(
        UUID playerUUID,
        String playerName,
        int duelId,
        int lapNumber,
        double lapTime,
        String trackName
    ) {
        String sql =
            "INSERT INTO fr_timetrial_dueltimes (playerName, duel_id, time, checkpointsReached, finished) VALUES (?, ?, ?, ?, ?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, playerUUID.toString());
                pstmt.setInt(2, duelId);
                pstmt.setDouble(3, lapTime);
                pstmt.setInt(4, 0); // Checkpoints are not used in lap duels
                pstmt.setBoolean(5, false); // Mark as not finished (it's just a lap)

                pstmt.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao salvar tempo de volta do duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    /**
     * Salva o tempo total final de um jogador no duelo.
     * Este é o tempo usado para o PB (Personal Best).
     */

    public void saveDuelFinalTime(
        UUID playerUUID,
        String playerName,
        int duelId,
        double totalTime,
        String trackName
    ) {
        String sql =
            "INSERT INTO fr_timetrial_dueltimes (playerName, duel_id, time, checkpointsReached, finished) VALUES (?, ?, ?, ?, ?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, playerUUID.toString());
                pstmt.setInt(2, duelId);
                pstmt.setDouble(3, totalTime);
                pstmt.setInt(4, 0); // Checkpoints are not used in duels
                pstmt.setBoolean(5, true); // Mark as finished (total time)

                pstmt.executeUpdate();
                db.plugin
                    .getDebugManager()
                    .logDuelSystem(
                        "[FormulaRacing] Tempo final salvo para " +
                            playerName +
                            " no duelo #" +
                            duelId +
                            ": " +
                            String.format("%.3f", totalTime) +
                            "s"
                    );
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao salvar tempo final do duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    /**
     * Busca o melhor tempo de volta do jogador no duelo atual (apenas voltas não finalizadas)
     * Retorna null se não houver nenhuma volta registrada ainda
     */

    public Double getPlayerBestLapTimeInDuel(
        UUID playerUUID,
        int duelId
    ) {
        String sql =
            "SELECT MIN(time) FROM fr_timetrial_dueltimes WHERE playerName = ? AND duel_id = ? AND finished = 0";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, playerUUID.toString());
                pstmt.setInt(2, duelId);

                ResultSet rs = pstmt.executeQuery();
                if (rs.next()) {
                    double time = rs.getDouble(1);
                    // If it returns 0, it means there are no records (MIN returns 0 instead of NULL in some cases)
                    return (time > 0) ? time : null;
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao buscar melhor volta no duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    /**
     * Salva o tempo de um checkpoint específico durante um duelo.
     * Usado para cálculo de delta em tempo real.
     */

    public void saveDuelCheckpointTime(
        UUID playerUUID,
        int duelId,
        String trackName,
        int checkpointId,
        double time
    ) {
        // ✅ Remove only spaces, without toLowerCase
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "INSERT OR REPLACE INTO fr_timetrial_duels_checkpoint_times " +
            "(timetrial_id, duel_id, player_uuid, trackNameWS, checkpointId, time) " +
            "VALUES (0, ?, ?, ?, ?, ?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setInt(1, duelId);
                pstmt.setString(2, playerUUID.toString());
                pstmt.setString(3, trackNameWS);
                pstmt.setInt(4, checkpointId);
                pstmt.setDouble(5, time);

                pstmt.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao salvar checkpoint do duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    /**
     * Recupera os tempos de todos os checkpoints do jogador no duelo atual.
     * Usado para calcular delta comparando com checkpoints da melhor volta.
     */

    public Map<Integer, Double> getDuelCheckpointTimes(
        UUID playerUUID,
        int duelId
    ) {
        Map<Integer, Double> checkpointTimes = new HashMap<>();
        String sql =
            "SELECT checkpointId, time FROM fr_timetrial_duels_checkpoint_times " +
            "WHERE player_uuid = ? AND duel_id = ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, playerUUID.toString());
                pstmt.setInt(2, duelId);

                ResultSet rs = pstmt.executeQuery();
                while (rs.next()) {
                    checkpointTimes.put(
                        rs.getInt("checkpointId"),
                        rs.getDouble("time")
                    );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao buscar checkpoints do duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return checkpointTimes;
    }

    /**
     * Limpa todos os checkpoint times de um jogador em um duelo específico.
     * Usado quando o jogador inicia uma nova volta.
     */

    public void clearDuelCheckpointTimes(
        UUID playerUUID,
        int duelId
    ) {
        String sql =
            "DELETE FROM fr_timetrial_duels_checkpoint_times WHERE player_uuid = ? AND duel_id = ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, playerUUID.toString());
                pstmt.setInt(2, duelId);

                pstmt.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[FormulaRacing] Erro ao limpar checkpoints do duelo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }
}
