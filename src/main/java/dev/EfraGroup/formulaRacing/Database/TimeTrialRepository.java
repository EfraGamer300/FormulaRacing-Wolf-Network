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

final class TimeTrialRepository {
    private final DatabaseManager db;

    TimeTrialRepository(DatabaseManager db) {
        this.db = db;
    }

    public List<PlayerTime> getLeaderboardJava(String trackName) {
        List<PlayerTime> leaderboard = new ArrayList<>();
        String trackWS = trackName.replaceAll("\\s+", "");

        try {
            int totalCheckpoints = db.getCheckpointCount(trackWS);

            String sql = """
            SELECT player_uuid, player_name, bestTime, checkpointsReached, finished
            FROM (
                SELECT *, ROW_NUMBER() OVER (
                    PARTITION BY player_uuid
                    ORDER BY
                        finished DESC,
                        CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                        checkpointsReached DESC,
                        bestTime ASC
                ) as rn
                FROM fr_player_times
                WHERE LOWER(trackNameWS) = LOWER(?) AND plataforma = 'JAVA'
            ) t
            WHERE rn = 1
            ORDER BY
                finished DESC,
                CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                checkpointsReached DESC,
                bestTime ASC
            """;

            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String uuidString = rs.getString("player_uuid");
                        UUID playerUuid = (uuidString != null) ? UUID.fromString(uuidString) : null;

                        leaderboard.add(db.new PlayerTime(
                                playerUuid,
                                rs.getString("player_name"),
                                rs.getDouble("bestTime"),
                                rs.getInt("checkpointsReached"),
                                totalCheckpoints,
                                rs.getBoolean("finished")
                        ));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return leaderboard;
    }

    /* =======================================================
          LEADERBOARD BEDROCK
    ======================================================= */

    public List<PlayerTime> getLeaderboardBedrock(String trackName) {
        List<PlayerTime> leaderboard = new ArrayList<>();
        String trackWS = trackName.replaceAll("\\s+", "");

        try {
            int totalCheckpoints = db.getCheckpointCount(trackWS);

            String sql = """
            SELECT player_uuid, player_name, bestTime, checkpointsReached, finished
            FROM (
                SELECT *, ROW_NUMBER() OVER (
                    PARTITION BY player_uuid
                    ORDER BY
                        finished DESC,
                        CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                        checkpointsReached DESC,
                        bestTime ASC
                ) as rn
                FROM fr_player_times
                WHERE LOWER(trackNameWS) = LOWER(?) AND plataforma = 'BEDROCK'
            ) t
            WHERE rn = 1
            ORDER BY
                finished DESC,
                CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                checkpointsReached DESC,
                bestTime ASC
            """;

            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String uuidString = rs.getString("player_uuid");
                        UUID playerUuid = (uuidString != null) ? UUID.fromString(uuidString) : null;

                        leaderboard.add(db.new PlayerTime(
                                playerUuid,
                                rs.getString("player_name"),
                                rs.getDouble("bestTime"),
                                rs.getInt("checkpointsReached"),
                                totalCheckpoints,
                                rs.getBoolean("finished")
                        ));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return leaderboard;
    }


    /**
     * ✅ MIGRAÇÃO: Normaliza todos os trackNameWS no banco de dados
     * Converte para lowercase e remove espaços
     * Atualiza TODAS as tabelas que referenciam trackNameWS
     */

    public Map<Integer, Double> getCheckpointTimes(
        UUID playerUUID,
        String trackName
    ) {
        Map<Integer, Double> checkpointTimes = new HashMap<>();
        // ✅ Remove only spaces, without toLowerCase
        String trackNameWS = trackName.replaceAll("\\s+", "");

        // ✅ CORRECT LOGIC: Fetch checkpoints from the fastest time THAT HAS saved checkpoints
        // Does not fetch absolute PB, because it may not have checkpoints (done before the system)
        // This ensures the delta always compares with a valid lap that has saved data
        String sql =
            "SELECT ct.checkpointId, ct.time " +
            "FROM fr_checkpoint_times ct " +
            "INNER JOIN fr_player_times pt ON ct.timetrial_id = pt.id " +
            "WHERE ct.player_uuid = ? AND LOWER(ct.trackNameWS) = LOWER(?) " +
            "AND pt.finished = TRUE " +
            "AND pt.id = (" +
            "    SELECT pt2.id FROM fr_player_times pt2 " +
            "    WHERE pt2.player_uuid = ? AND LOWER(pt2.trackNameWS) = LOWER(?) " +
            "    AND pt2.finished = TRUE " +
            "    AND EXISTS (" + // ✅ CRITICAL: Only considers times that HAVE checkpoints
            "        SELECT 1 FROM fr_checkpoint_times ct3 " +
            "        WHERE ct3.timetrial_id = pt2.id LIMIT 1" +
            "    ) " +
            "    ORDER BY pt2.bestTime ASC LIMIT 1" + // The fastest THAT HAS checkpoints
            ")";

        try {
            Connection conn = db.getOrConnect();

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                ps.setString(2, trackNameWS);
                ps.setString(3, playerUUID.toString());
                ps.setString(4, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        checkpointTimes.put(
                            rs.getInt("checkpointId"),
                            rs.getDouble("time")
                        );
                    }
                }
            }

            // 🔍 DEBUG: Detailed log
            if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                if (checkpointTimes.isEmpty()) {
                    // Checks if there is a PB WITHOUT checkpoints
                    String debugSql =
                        "SELECT bestTime FROM fr_player_times " +
                        "WHERE player_uuid = ? AND LOWER(trackNameWS) = LOWER(?) " +
                        "AND finished = TRUE ORDER BY bestTime ASC LIMIT 1";
                    try (
                        PreparedStatement psDebug = conn.prepareStatement(
                            debugSql
                        )
                    ) {
                        psDebug.setString(1, playerUUID.toString());
                        psDebug.setString(2, trackNameWS);
                        try (ResultSet rsDebug = psDebug.executeQuery()) {
                            if (rsDebug.next()) {
                                double pbTime = rsDebug.getDouble("bestTime");
                                db.plugin
                                    .getDebugManager()
                                    .logTimeTrialSystem(
                                        "§e[DB] PB de " +
                                            String.format("%.3f", pbTime) +
                                            "s existe mas SEM checkpoints - " +
                                            "delta só aparecerá após nova volta com checkpoints"
                                    );
                            } else {
                                db.plugin
                                    .getDebugManager()
                                    .logTimeTrialSystem(
                                        "§e[DB] Nenhum PB registrado - primeira volta"
                                    );
                            }
                        }
                    }
                } else {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§a[DB] Carregados " +
                                checkpointTimes.size() +
                                " checkpoints para comparação"
                        );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro ao buscar checkpoints: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return checkpointTimes;
    }

    /* =======================================================
          MÉTODOS DE DELEÇÃO, REGIÕES E CONSULTAS
======================================================= */

    public List<Map<String, Object>> getAllTimesOnTrackByPlayer(
        String trackName,
        String playerName,
        int page
    ) {
        List<Map<String, Object>> results = new ArrayList<>();
        int limit = 15;
        int offset = (page - 1) * limit;

        String sql =
            "SELECT bestTime, checkpointsReached, finished, created_at FROM fr_player_times " +
            "WHERE LOWER(trackNameWS) = LOWER(?) AND player_name = ? ORDER BY finished DESC, " +
            "CASE WHEN finished = 0 THEN checkpointsReached END DESC, " +
            "CASE WHEN finished = 1 THEN bestTime END ASC, created_at ASC LIMIT ? OFFSET ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.setString(2, playerName);
                ps.setInt(3, limit);
                ps.setInt(4, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    int pos = offset + 1;
                    while (rs.next()) {
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("pos", pos++);
                        entry.put("player", playerName);
                        entry.put("time", rs.getDouble("bestTime"));
                        entry.put(
                            "checkpoints",
                            rs.getInt("checkpointsReached")
                        );
                        entry.put("finished", rs.getBoolean("finished"));
                        entry.put("date", rs.getString("created_at"));
                        results.add(entry);
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return results;
    }

    /**
     * Normalized track names this player has ANY record on in fr_player_times:
     * a finished time, an incomplete run, or even a 0-checkpoint entry. Used by
     * /ttrn to only offer tracks the player has never touched.
     */

    public List<Map<String, Object>> getAllTimesOnTrack(
        String trackName,
        int page
    ) {
        List<Map<String, Object>> results = new ArrayList<>();
        int limit = 15;
        int offset = (page - 1) * limit;

        String sql =
            "SELECT ranked.player_name, ranked.bestTime, ranked.checkpointsReached, ranked.finished, ranked.created_at " +
            "FROM (SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.player_name ORDER BY t.finished DESC, " +
            "CASE WHEN t.finished = 0 THEN t.checkpointsReached END DESC, " +
            "CASE WHEN t.finished = 1 THEN t.bestTime END ASC) AS rn " +
            "FROM fr_player_times t WHERE LOWER(t.trackNameWS) = LOWER(?)) ranked WHERE ranked.rn = 1 " +
            "ORDER BY finished DESC, CASE WHEN finished = 0 THEN checkpointsReached END DESC, " +
            "CASE WHEN finished = 1 THEN bestTime END ASC LIMIT ? OFFSET ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    int pos = offset + 1;
                    while (rs.next()) {
                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("pos", pos++);
                        entry.put("player", rs.getString("player_name"));
                        entry.put("time", rs.getDouble("bestTime"));
                        entry.put(
                            "checkpoints",
                            rs.getInt("checkpointsReached")
                        );
                        entry.put("finished", rs.getBoolean("finished"));
                        entry.put("created_at", rs.getTimestamp("created_at"));
                        results.add(entry);
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return results;
    }

    public boolean setTrackMedalTime(String trackNameWS, String medalType, double timeSeconds) {
        String sql = "INSERT INTO fr_track_medals (trackNameWS, medal, time_seconds) VALUES (?, ?, ?) " +
                "ON CONFLICT(trackNameWS, medal) DO UPDATE SET time_seconds = excluded.time_seconds";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS.toLowerCase());
                ps.setString(2, medalType.toLowerCase());
                ps.setDouble(3, timeSeconds);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Busca todos os tempos de medalha de uma pista.
     *
     * @return mapa medalha -> tempo em segundos (vazio se não houver)
     */

    public Map<String, Double> getAllTrackMedalTimes(String trackNameWS) {
        Map<String, Double> times = new LinkedHashMap<>();
        String sql = "SELECT medal, time_seconds FROM fr_track_medals WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        times.put(rs.getString("medal"), rs.getDouble("time_seconds"));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return times;
    }

    /* =======================================================
       PLAYER MEDALS (fr_player_medals)
    ====================================================== */

    /**
     * Verifica se um jogador já possui uma medalha específica em uma pista.
     *
     * @param uuid      UUID do jogador
     * @param trackNameWS pista normalizada
     * @param medalType tipo da medalha (saphira/netherite/diamond/gold/silver/bronze)
     * @return true se o jogador já tem a medalha
     */

    public boolean playerHasMedal(UUID uuid, String trackNameWS, String medalType) {
        String sql = "SELECT 1 FROM fr_player_medals WHERE player_uuid = ? AND LOWER(trackNameWS) = LOWER(?) AND LOWER(medal) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, trackNameWS);
                ps.setString(3, medalType);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Concede uma medalha a um jogador (upsert).
     *
     * @param uuid      UUID do jogador
     * @param trackNameWS pista normalizada
     * @param medalType tipo da medalha
     * @param timeSeconds tempo que conquistou a medalha
     * @return true se salvou com sucesso
     */

    public boolean grantMedal(UUID uuid, String trackNameWS, String medalType, double timeSeconds) {
        String sql = "INSERT INTO fr_player_medals (player_uuid, trackNameWS, medal, time_seconds, achieved_at) " +
                "VALUES (?, ?, ?, ?, ?) " +
                "ON CONFLICT(player_uuid, trackNameWS, medal) DO UPDATE SET " +
                "time_seconds = excluded.time_seconds, " +
                "achieved_at = excluded.achieved_at";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, trackNameWS.toLowerCase());
                ps.setString(3, medalType.toLowerCase());
                ps.setDouble(4, timeSeconds);
                ps.setLong(5, System.currentTimeMillis());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Busca todas as medalhas de um jogador em uma pista.
     *
     * @param uuid      UUID do jogador
     * @param trackNameWS pista normalizada
     * @return mapa medalha -> tempo em segundos
     */

    public Map<String, Double> getPlayerMedals(UUID uuid, String trackNameWS) {
        Map<String, Double> medals = new LinkedHashMap<>();
        String sql = "SELECT medal, time_seconds FROM fr_player_medals WHERE player_uuid = ? AND LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        medals.put(rs.getString("medal"), rs.getDouble("time_seconds"));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return medals;
    }

    /* =======================================================
       LEADERBOARD, GRIDS, CÃMERAS E CONFIGS
    ====================================================== */

    public List<PlayerTime> getLeaderboard(String trackName) {
        List<PlayerTime> leaderboard = new ArrayList<>();
        String trackWS = trackName.replaceAll("\\s+", "");

        try {
            int totalCheckpoints = db.getCheckpointCount(trackWS);

            // SQL Refactored to ensure correct ordering:
            // 1. Those who finished (finished = 1) come before those who did not finish (finished = 0).
            // 2. Among those who finished: Lowest time wins.
            // 3. Among those who did NOT finish: Most checkpoints wins.
            // 4. If tied on checkpoints: Lowest time wins.
            String sql = """
                SELECT player_uuid, player_name, bestTime, checkpointsReached, finished
                FROM (
                    SELECT *, ROW_NUMBER() OVER (
                        PARTITION BY player_uuid
                        ORDER BY
                            finished DESC,
                            CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                            checkpointsReached DESC,
                            bestTime ASC
                    ) as rn
                    FROM fr_player_times
                    WHERE LOWER(trackNameWS) = LOWER(?)
                ) t
                WHERE rn = 1
                ORDER BY
                    finished DESC,
                    CASE WHEN finished = 1 THEN bestTime ELSE 999999 END ASC,
                    checkpointsReached DESC,
                    bestTime ASC
                """;

            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String uuidString = rs.getString("player_uuid");
                        UUID playerUuid = (uuidString != null)
                            ? UUID.fromString(uuidString)
                            : null;

                        leaderboard.add(
                            db.new PlayerTime(
                                playerUuid,
                                rs.getString("player_name"),
                                rs.getDouble("bestTime"),
                                rs.getInt("checkpointsReached"),
                                totalCheckpoints,
                                rs.getBoolean("finished")
                            )
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return leaderboard;
    }

    public void saveCheckpointTimes(
        Connection conn,
        UUID playerUUID,
        String trackName,
        Integer newTimetrialId,
        double newTime,
        int newCheckpointsCount,
        boolean newFinished
    ) throws SQLException {
        try {
            // O trackNameWS é sempre guardado em minúsculas (ver createTrack). Gravar
            // aqui a forma como veio do jogador criava linhas duplicadas que só diferiam
            // em caixa, e que colidiam na PRIMARY KEY (player_uuid, trackNameWS, checkpointId)
            // assim que o nome era normalizado.
            String trackNameWS = trackName.replaceAll("\\s+", "").toLowerCase();
            double roundedNewTime = Math.round(newTime * 1000.0) / 1000.0;

            List<TimerUtils.CheckpointData> newCheckpoints = db.plugin
                .getTimerUtils()
                .getTempCheckpoints(playerUUID);

            // DEBUG: Detailed log
            if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                if (newCheckpoints == null) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§c[DB] getTempCheckpoints retornou NULL para " +
                                trackNameWS
                        );
                } else if (newCheckpoints.isEmpty()) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§c[DB] getTempCheckpoints retornou VAZIO para " +
                                trackNameWS
                        );
                } else {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§e[DB] Total de checkpoints temporários: " +
                                newCheckpoints.size()
                        );
                }
            }

            if (newCheckpoints == null || newCheckpoints.isEmpty()) {
                return;
            }

            // 🔹 CRITICAL FIX: Filter only the checkpoints of the current track!
            // This prevents saving checkpoints from other tracks when the player changes track
            List<TimerUtils.CheckpointData> filteredCheckpoints =
                new ArrayList<>();
            for (TimerUtils.CheckpointData cp : newCheckpoints) {
                if (
                    cp.getTrack().replace(" ", "").equalsIgnoreCase(trackNameWS)
                ) {
                    filteredCheckpoints.add(cp);
                }
            }

            // DEBUG: Log after filter
            if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                db.plugin
                    .getDebugManager()
                    .logTimeTrialSystem(
                        "§a[DB] Após filtro: " +
                            filteredCheckpoints.size() +
                            " checkpoints para " +
                            trackNameWS +
                            " (timetrial_id=" +
                            newTimetrialId +
                            ")"
                    );
                for (TimerUtils.CheckpointData cp : filteredCheckpoints) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "  → CP " +
                                cp.getId() +
                                " @ " +
                                String.format("%.3f", cp.getTime()) +
                                "s"
                        );
                }
            }

            if (filteredCheckpoints.isEmpty()) {
                db.plugin
                    .getDebugManager()
                    .logTimeTrialSystem(
                        "§c[DB] Nenhum checkpoint da pista " +
                            trackNameWS +
                            " encontrado! Checkpoints são de outras pistas."
                    );
                return;
            }

            // Use the filtered list instead of the original
            newCheckpoints = filteredCheckpoints;

            // --- COMPARISON LOGIC ---
            // 🔹 CRITICAL FIX: Fetch the best COMPLETE time (finished=1) THAT HAS SAVED CHECKPOINTS
            // Ignores orphan records (times without checkpoints)
            Integer oldTimetrialId = null;
            double oldTime = Double.MAX_VALUE;
            int oldCheckpoints = 0;
            boolean oldFinished = false;

            String sqlQueryOld =
                "SELECT pt.id, pt.bestTime, pt.checkpointsReached, pt.finished " +
                "FROM fr_player_times pt " +
                "INNER JOIN fr_checkpoint_times ct ON ct.timetrial_id = pt.id " +
                "WHERE pt.player_uuid = ? AND pt.trackNameWS = ? AND pt.finished = 1 " +
                "GROUP BY pt.id " +
                "ORDER BY pt.bestTime ASC LIMIT 1";

            try (PreparedStatement ps = conn.prepareStatement(sqlQueryOld)) {
                ps.setString(1, playerUUID.toString());
                ps.setString(2, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        oldTimetrialId = rs.getInt("id");
                        oldTime = rs.getDouble("bestTime");
                        oldCheckpoints = rs.getInt("checkpointsReached");
                        oldFinished = rs.getBoolean("finished");

                        if (
                            db.plugin.getDebugManager().isTimeTrialSystemEnabled()
                        ) {
                            db.plugin
                                .getDebugManager()
                                .logTimeTrialSystem(
                                    "§e[DB] Tempo anterior COM checkpoints: id=" +
                                        oldTimetrialId +
                                        ", tempo=" +
                                        oldTime +
                                        "s"
                                );
                        }
                    } else {
                        if (
                            db.plugin.getDebugManager().isTimeTrialSystemEnabled()
                        ) {
                            db.plugin
                                .getDebugManager()
                                .logTimeTrialSystem(
                                    "§a[DB] Nenhum tempo anterior COM checkpoints → Salvando PRIMEIRO tempo válido!"
                                );
                        }
                    }
                }
            }

            boolean newIsBetter =
                (oldTimetrialId == null) ||
                (!oldFinished && newFinished) ||
                (oldFinished && newFinished && roundedNewTime <= oldTime) ||
                (!oldFinished &&
                    !newFinished &&
                    (newCheckpointsCount > oldCheckpoints ||
                        (newCheckpointsCount == oldCheckpoints &&
                            roundedNewTime <= oldTime)));

            if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                if (newIsBetter) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§a[DB] Novo tempo É MELHOR → Salvando checkpoints!"
                        );
                } else {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§c[DB] Novo tempo NÃO é melhor → Descartando checkpoints (old=" +
                                oldTime +
                                "s, new=" +
                                roundedNewTime +
                                "s)"
                        );
                }
            }

            if (!newIsBetter) {
                return;
            }

            // 🔹 NEW: Delete checkpoints from the PREVIOUS time (old record) before saving the new one
            if (oldTimetrialId != null) {
                String sqlDeleteOld =
                    "DELETE FROM fr_checkpoint_times WHERE timetrial_id = ?";
                try (
                    PreparedStatement psDel = conn.prepareStatement(
                        sqlDeleteOld
                    )
                ) {
                    psDel.setInt(1, oldTimetrialId);
                    int deleted = psDel.executeUpdate();

                    if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                        db.plugin
                            .getDebugManager()
                            .logTimeTrialSystem(
                                "§c[DB] Checkpoints antigos deletados (timetrial_id=" +
                                    oldTimetrialId +
                                    ", total=" +
                                    deleted +
                                    ")"
                            );
                    }
                } catch (SQLException e) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "⚠️ Falha ao deletar checkpoints antigos (id=" +
                                oldTimetrialId +
                                "): " +
                                e.getMessage()
                        );
                }
            }

            String sqlInsert =
                "INSERT OR REPLACE INTO fr_checkpoint_times (timetrial_id, player_uuid, checkpointId, time, trackNameWS) VALUES (?, ?, ?, ?, ?)";

            try {
                db.executeCheckpointBatch(
                    conn,
                    sqlInsert,
                    newCheckpoints,
                    playerUUID,
                    trackNameWS,
                    newTimetrialId
                );

                if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "§a[DB] ✅ Checkpoints SALVOS com sucesso! (timetrial_id=" +
                                newTimetrialId +
                                ", total=" +
                                newCheckpoints.size() +
                                ")"
                        );
                }
                db.clearCheckpointsCache(trackNameWS); // Added
            } catch (SQLException e) {
                if (
                    e.getMessage().contains("CONSTRAINT") ||
                    e.getMessage().contains("UNIQUE")
                ) {
                    db.plugin
                        .getDebugManager()
                        .logDatabaseOperation(
                            "[FormulaRacing] Conflito de PK detectado para " +
                                playerUUID +
                                ". Tentando recuperação forçada..."
                        );

                    String sqlForceDelete =
                        "DELETE FROM fr_checkpoint_times WHERE player_uuid = ? AND LOWER(trackNameWS) = LOWER(?)";
                    try (
                        PreparedStatement psDel = conn.prepareStatement(
                            sqlForceDelete
                        )
                    ) {
                        psDel.setString(1, playerUUID.toString());
                        psDel.setString(2, trackNameWS);
                        psDel.executeUpdate();
                    }

                    // Try to insert again after forced delete
                    db.executeCheckpointBatch(
                        conn,
                        sqlInsert,
                        newCheckpoints,
                        playerUUID,
                        trackNameWS,
                        newTimetrialId
                    );
                    db.clearCheckpointsCache(trackNameWS); // Added
                    db.plugin
                        .getDebugManager()
                        .logDatabaseOperation(
                            "[FormulaRacing] Recuperação concluída com sucesso."
                        );
                } else {
                    // If it's another error that is not a constraint, forward to log
                    throw e;
                }
            }
        } finally {
            db.plugin.getTimerUtils().clearTempCheckpoints(playerUUID);
        }
    }

    void executeCheckpointBatch(
        Connection conn,
        String sql,
        List<TimerUtils.CheckpointData> checkpoints,
        UUID uuid,
        String track,
        int tid
    ) throws SQLException {
        if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
            db.plugin
                .getDebugManager()
                .logTimeTrialSystem(
                    "§e[DB BATCH] Inserindo " +
                        checkpoints.size() +
                        " checkpoints para timetrial_id=" +
                        tid
                );
        }

        try (PreparedStatement psIns = conn.prepareStatement(sql)) {
            int count = 0;
            for (TimerUtils.CheckpointData cp : checkpoints) {
                psIns.setInt(1, tid);
                psIns.setString(2, uuid.toString());
                psIns.setInt(3, cp.getId());
                psIns.setDouble(4, Math.round(cp.getTime() * 1000.0) / 1000.0);
                psIns.setString(5, track);
                psIns.addBatch();
                count++;
            }

            int[] results = psIns.executeBatch();

            if (db.plugin.getDebugManager().isTimeTrialSystemEnabled()) {
                int successCount = 0;
                for (int result : results) {
                    if (result >= 0) successCount++;
                }
                db.plugin
                    .getDebugManager()
                    .logTimeTrialSystem(
                        "§a[DB BATCH] Batch executado: " +
                            successCount +
                            "/" +
                            count +
                            " inserções bem-sucedidas"
                    );
            }
        }
    }

    /**
     * 🧹 Remove checkpoints órfãos (timetrial_id não existe mais em fr_player_times)
     * Garante integridade referencial no banco de dados
     */

    public void saveFullTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int checkpointsReached
    ) {
        db.saveSoloFullTime(
            playerUUID,
            playerName,
            trackName,
            db.legacyOfficialTime(time),
            checkpointsReached
        );
    }

    OfficialTime legacyOfficialTime(double seconds) {
        long roundedMs = Math.round(seconds * 1000.0);
        roundedMs = (roundedMs + 25L) / 50L * 50L;
        long safeMs = Math.max(0L, roundedMs);
        int officialTicks = (int) Math.min(Integer.MAX_VALUE, safeMs / 50L);
        int displayMillis = (int) Math.min(Integer.MAX_VALUE, safeMs);
        return new OfficialTime(officialTicks, displayMillis, "LEGACY", null);
    }

    /**
     * Persists a solo result using the official tick time and a separate display time.
     * The legacy bestTime column remains the official time expressed in seconds.
     */

    public void saveSoloFullTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        OfficialTime officialTime,
        int checkpointsReached
    ) {
        if (officialTime == null || playerUUID == null || trackName == null) return;

        String trackNameWS = trackName.replaceAll("\\s+", "");
        double officialSeconds = officialTime.officialTicks() / 20.0;

        try {
            Connection conn = db.getOrConnect();

            if (officialTime.runId() != null) {
                String existingRunSql =
                    "SELECT 1 FROM fr_player_times WHERE run_id = ? LIMIT 1";
                try (PreparedStatement psExisting = conn.prepareStatement(existingRunSql)) {
                    psExisting.setString(1, officialTime.runId().toString());
                    try (ResultSet rsExisting = psExisting.executeQuery()) {
                        if (rsExisting.next()) return;
                    }
                }
            }

            // --- RECORD LOGIC (DISCORD) ---
            String prevBestPlayer = null;
            double prevBestTime = Double.MAX_VALUE;
            double playerOwnBestTime = Double.MAX_VALUE;
            double playerBestTimeWithCheckpoints = Double.MAX_VALUE;
            boolean isNewGlobalRecord = false;

            db.plugin
                .getDebugManager()
                .logTimeTrialSystem(
                    "[saveFullTime] Verificando recorde para " +
                        playerName +
                        " na pista " +
                        trackName +
                        " com tempo " +
                        officialSeconds
                );

            // FIRST: Fetch the player's OWN best time (ONLY COMPLETE laps)
            String ownBestSql =
                "SELECT bestTime FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?) AND player_uuid = ? AND finished = TRUE ORDER BY " +
                DatabaseManager.officialOrderBy("") +
                " LIMIT 1";
            try (PreparedStatement psOwn = conn.prepareStatement(ownBestSql)) {
                psOwn.setString(1, trackNameWS);
                psOwn.setString(2, playerUUID.toString());
                try (ResultSet rsOwn = psOwn.executeQuery()) {
                    if (rsOwn.next()) {
                        playerOwnBestTime = rsOwn.getDouble("bestTime");
                        db.plugin
                            .getDebugManager()
                            .logTimeTrialSystem(
                                "[saveFullTime] Melhor tempo anterior do jogador: " +
                                    playerOwnBestTime
                            );
                    }
                }
            }

            // NEW: Fetch the player's best time THAT HAS SAVED CHECKPOINTS
            String ownBestWithCheckpointsSql =
                "SELECT pt.bestTime " +
                "FROM fr_player_times pt " +
                "INNER JOIN fr_checkpoint_times ct ON ct.timetrial_id = pt.id " +
                "WHERE pt.player_uuid = ? AND pt.trackNameWS = ? AND pt.finished = TRUE " +
                "GROUP BY pt.id " +
                "ORDER BY " +
                DatabaseManager.officialOrderBy("pt.") +
                " LIMIT 1";
            try (
                PreparedStatement psCheckpoints = conn.prepareStatement(
                    ownBestWithCheckpointsSql
                )
            ) {
                psCheckpoints.setString(1, playerUUID.toString());
                psCheckpoints.setString(2, trackNameWS);
                try (ResultSet rsCheckpoints = psCheckpoints.executeQuery()) {
                    if (rsCheckpoints.next()) {
                        playerBestTimeWithCheckpoints = rsCheckpoints.getDouble(
                            "bestTime"
                        );
                        db.plugin
                            .getDebugManager()
                            .logTimeTrialSystem(
                                "[saveFullTime] Melhor tempo COM checkpoints do jogador: " +
                                    playerBestTimeWithCheckpoints
                            );
                    }
                }
            }

            // IF THE TIME IS NOT BETTER THAN THE PLAYER'S OWN TIME, DO NOT SAVE THE TIME
            // BUT CAN STILL SAVE CHECKPOINTS IF IT IS BETTER THAN THE CHECKPOINT TIME
            OfficialTime previousOfficialTime = db.getPlayerBestOfficialTime(
                playerUUID,
                trackNameWS
            );
            boolean shouldSaveTime = officialTime.isBetterThan(previousOfficialTime);
            boolean shouldSaveCheckpoints = officialSeconds < playerBestTimeWithCheckpoints;

            if (!shouldSaveTime && !shouldSaveCheckpoints) {
                db.plugin
                    .getDebugManager()
                    .logTimeTrialSystem(
                        "[saveFullTime] ⏭️ Tempo não é melhor que o recorde (" +
                            playerOwnBestTime +
                            ") nem que o melhor com checkpoints (" +
                            playerBestTimeWithCheckpoints +
                            "). Não salvando."
                    );
                return;
            }

            if (!shouldSaveTime && shouldSaveCheckpoints) {
                db.plugin
                    .getDebugManager()
                    .logTimeTrialSystem(
                        "[saveFullTime] ✅ Tempo não é recorde, mas é melhor que o melhor com checkpoints. Salvando APENAS checkpoints para delta."
                    );
            }

            // SECOND: Fetch the GLOBAL best time (from any player, ONLY COMPLETE laps) - ONLY IF SAVING TIME
            if (shouldSaveTime) {
                String globalRecordSql =
                    "SELECT player_name, bestTime FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?) AND finished = TRUE ORDER BY " +
                    DatabaseManager.officialOrderBy("") +
                    " LIMIT 1";
                try (
                    PreparedStatement psCheck = conn.prepareStatement(
                        globalRecordSql
                    )
                ) {
                    psCheck.setString(1, trackNameWS);
                    try (ResultSet rs = psCheck.executeQuery()) {
                        if (rs.next()) {
                            prevBestTime = rs.getDouble("bestTime");
                            prevBestPlayer = rs.getString("player_name");
                            db.plugin
                                .getDebugManager()
                                .logTimeTrialSystem(
                                    "[saveFullTime] Melhor tempo GLOBAL da pista: " +
                                        prevBestPlayer +
                                        " = " +
                                        prevBestTime
                                );

                            // It's a record ONLY if:
                            // 1. New time < current global record time
                            // 2. And the global record is NOT by the player themselves (or it is, but improved)
                            if (officialSeconds < (prevBestTime - 0.001)) {
                                // Beat the global record
                                if (prevBestPlayer.equals(playerName)) {
                                    // It's the player themselves, improving their own record
                                    db.plugin
                                        .getDebugManager()
                                        .logTimeTrialSystem(
                                            "[saveFullTime] ✅ Jogador melhorou seu PRÓPRIO recorde!"
                                        );
                                } else {
                                    // Beat another player's record
                                    db.plugin
                                        .getDebugManager()
                                        .logTimeTrialSystem(
                                            "[saveFullTime] ✅ NOVO RECORDE! " +
                                                playerName +
                                                " bateu o tempo de " +
                                                prevBestPlayer
                                        );
                                }
                                isNewGlobalRecord = true;
                            } else {
                                db.plugin
                                    .getDebugManager()
                                    .logTimeTrialSystem(
                                        "[saveFullTime] ❌ Não é recorde global. Tempo atual: " +
                                            officialSeconds +
                                            " vs melhor: " +
                                            prevBestTime
                                    );
                            }
                        } else {
                            // No time on the track yet = first record!
                            db.plugin
                                .getDebugManager()
                                .logTimeTrialSystem(
                                    "[saveFullTime] ✅ PRIMEIRO RECORDE da pista!"
                                );
                            isNewGlobalRecord = true;
                        }
                    }
                }

                if (isNewGlobalRecord) {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "[saveFullTime] 📢 Enviando mensagem de recorde para o Discord!"
                        );

                    // ✅ FIX: Fetch the track's display name for Discord
                    String displayTrackName = trackName;
                    try (
                        PreparedStatement psName = conn.prepareStatement(
                            "SELECT trackName FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1"
                        )
                    ) {
                        psName.setString(1, trackNameWS);
                        try (ResultSet rsName = psName.executeQuery()) {
                            if (rsName.next()) {
                                displayTrackName = rsName.getString(
                                    "trackName"
                                );
                            }
                        }
                    } catch (SQLException ignored) {
                        // If the name SELECT fails, use what we already have (fail-safe)
                    }

                    DiscordUtils.sendRecordMessage(
                        db.plugin,
                        playerName,
                        officialSeconds,
                        prevBestPlayer,
                        (prevBestTime == Double.MAX_VALUE ? 0 : prevBestTime),
                        displayTrackName
                    );

                    if (prevBestPlayer != null && !prevBestPlayer.isEmpty() && prevBestTime > 0 && !playerName.equalsIgnoreCase(prevBestPlayer)) {
                        Bukkit.broadcastMessage("§e" + playerName + " fez o recorde da pista " + displayTrackName);
                    }
                } else {
                    db.plugin
                        .getDebugManager()
                        .logTimeTrialSystem(
                            "[saveFullTime] Não enviando para Discord (não é recorde global)"
                        );
                }
            }

// --- WRITE TRANSACTION ---
            try {
                conn.setAutoCommit(false);

                Integer generatedId = null;

                // Determines the platform via Floodgate (falls back to name prefix)
                String platform = db.resolvePlatform(playerUUID, playerName);

                if (shouldSaveTime || shouldSaveCheckpoints) {
                    generatedId = db.insertSoloTime(
                        conn,
                        trackNameWS,
                        playerUUID,
                        playerName,
                        officialSeconds,
                        checkpointsReached,
                        platform,
                        officialTime
                    );
                }

                if (!shouldSaveTime && shouldSaveCheckpoints) {
                    db.plugin.getDebugManager().logTimeTrialSystem(
                            "[saveFullTime] ✅ Registro criado para checkpoints (não é PB, mas tem checkpoints melhores)"
                    );
                }

                if (generatedId != null) {
                    db.saveCheckpointTimes(
                        conn,
                        playerUUID,
                        trackNameWS,
                        generatedId,
                        officialSeconds,
                        checkpointsReached,
                        true
                    );
                }

                conn.commit();
            } catch (Exception e) {
                if (conn != null) conn.rollback();
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "❌ Erro na transação de FullTime: " + e.getMessage()
                    );
            } finally {
                if (conn != null && !conn.isClosed()) conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    Integer insertSoloTime(
        Connection conn,
        String trackNameWS,
        UUID playerUUID,
        String playerName,
        double officialSeconds,
        int checkpointsReached,
        String platform,
        OfficialTime officialTime
    ) throws SQLException {
        String insertSql =
            "INSERT INTO fr_player_times (trackNameWS, player_uuid, player_name, bestTime, checkpointsReached, finished, plataforma, official_ticks, display_millis, timing_source, run_id) " +
            "VALUES (?, ?, ?, ?, ?, TRUE, ?, ?, ?, ?, ?)";
        try (
            PreparedStatement ps = conn.prepareStatement(
                insertSql,
                Statement.RETURN_GENERATED_KEYS
            )
        ) {
            ps.setString(1, trackNameWS);
            ps.setString(2, playerUUID.toString());
            ps.setString(3, playerName);
            ps.setDouble(4, officialSeconds);
            ps.setInt(5, checkpointsReached);
            ps.setString(6, platform);
            ps.setInt(7, officialTime.officialTicks());
            ps.setInt(8, officialTime.displayMillis());
            ps.setString(9, officialTime.source());
            ps.setString(10, officialTime.runId() == null ? null : officialTime.runId().toString());
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        return null;
    }

    public void savePartialTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int lastCheckpoint
    ) {
        if (lastCheckpoint <= 0) return;
        String trackNameWS = trackName.replaceAll("\\s+", "").toLowerCase();
        // Round to nearest tick (50ms) for clean display on Folia
        long roundedMs = Math.round(time * 1000.0);
        roundedMs = (roundedMs + 25L) / 50L * 50L;
        double roundedTime = roundedMs / 1000.0;

        try {
            Connection conn = db.getOrConnect();

            try {
                conn.setAutoCommit(false);

                // Sempre salva a parcial, mesmo sem ser recorde na contagem.
                Integer generatedId = null;

                // Determines the platform via Floodgate (falls back to name prefix)
                String platform = db.resolvePlatform(playerUUID, playerName);

                String insertSql =
                        "INSERT INTO fr_player_times (trackNameWS, player_uuid, player_name, bestTime, checkpointsReached, finished, plataforma) VALUES (?, ?, ?, ?, ?, FALSE, ?)";

                try (
                        PreparedStatement ps = conn.prepareStatement(
                                insertSql,
                                Statement.RETURN_GENERATED_KEYS
                        )
                ) {
                    ps.setString(1, trackNameWS);
                    ps.setString(2, playerUUID.toString());
                    ps.setString(3, playerName);
                    ps.setDouble(4, roundedTime);
                    ps.setInt(5, lastCheckpoint);
                    ps.setString(6, platform); // salva a plataforma
                    ps.executeUpdate();

                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) generatedId = keys.getInt(1);
                    }
                }

                if (generatedId != null) {
                    db.saveCheckpointTimes(
                        conn,
                        playerUUID,
                        trackNameWS,
                        generatedId,
                        roundedTime,
                        lastCheckpoint,
                        false
                    );
                }
                conn.commit();
            } catch (SQLException e) {
                if (conn != null) conn.rollback();
                throw e;
            } finally {
                if (conn != null && !conn.isClosed()) conn.setAutoCommit(true);
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "❌ Erro ao salvar tempo parcial: " + e.getMessage()
                );
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public Object[] getPlayerBestTime(
        String playerName,
        String trackName
    ) {
        String sql =
            "SELECT pt.bestTime, pt.checkpointsReached, pt.finished, pt.created_at " +
            "FROM fr_player_times pt " +
            "WHERE pt.player_name = ? " +
            "AND LOWER(pt.trackNameWS) = LOWER(?) " +
            "AND pt.finished = TRUE " +
            "ORDER BY " + DatabaseManager.officialOrderBy("pt.") + " " +
            "LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerName);
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new Object[] {
                            rs.getDouble("bestTime"),
                            rs.getInt("checkpointsReached"),
                            rs.getBoolean("finished"),
                            rs.getTimestamp("created_at"),
                        };
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /**
     * Returns the official/display time for a player's best completed run.
     * The legacy getPlayerBestTime() array shape is intentionally unchanged.
     */

    public OfficialTime getPlayerBestOfficialTime(
        String playerName,
        String trackName
    ) {
        String sql =
            "SELECT bestTime, official_ticks, display_millis, timing_source, run_id " +
            "FROM fr_player_times " +
            "WHERE player_name = ? " +
            "AND LOWER(trackNameWS) = LOWER(?) " +
            "AND finished = TRUE " +
            "ORDER BY " + DatabaseManager.officialOrderBy("") + " " +
            "LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerName);
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return DatabaseManager.officialTimeFromResultSet(
                            rs,
                            "official_ticks",
                            "display_millis",
                            "timing_source",
                            "run_id"
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /** UUID variant for callers that do not want to resolve the current player name. */

    public OfficialTime getPlayerBestOfficialTime(
        UUID playerUUID,
        String trackName
    ) {
        if (playerUUID == null) return null;
        String sql =
            "SELECT bestTime, official_ticks, display_millis, timing_source, run_id " +
            "FROM fr_player_times " +
            "WHERE player_uuid = ? " +
            "AND LOWER(trackNameWS) = LOWER(?) " +
            "AND finished = TRUE " +
            "ORDER BY " + DatabaseManager.officialOrderBy("") + " " +
            "LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUUID.toString());
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return DatabaseManager.officialTimeFromResultSet(
                            rs,
                            "official_ticks",
                            "display_millis",
                            "timing_source",
                            "run_id"
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /** Compares official ticks first, then display milliseconds, with null-last semantics. */

    public Double getPlayerBestFinishedTime(UUID uuid, String trackName) {
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql = """
            SELECT MIN(bestTime) as bestTime
            FROM fr_player_times
            WHERE player_uuid = ? AND LOWER(trackNameWS) = LOWER(?) AND finished = TRUE
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        double time = rs.getDouble("bestTime");
                        if (rs.wasNull()) return null;
                        return time;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /**
     * Returns the player's position on the track's time-trial board, or {@code 0}
     * when they have no recorded time on it at all.
     *
     * <p>Unfinished runs are included: a player who reset mid-lap still has a
     * partial time, and excluding them left the position blank. Ordering mirrors
     * {@link #getTopTimes(String)} exactly — finished runs first (by official
     * ticks, then display millis), then unfinished ones ranked by how many
     * checkpoints they reached — so the number shown next to a player always
     * matches their actual row on the board.
     *
     * <p>Each player is reduced to their single best run first
     * ({@code player_rn = 1}), then {@code DENSE_RANK} assigns the position,
     * preserving the legacy tie semantics (equal times share a position).
     */

    public int getPlayerRank(UUID playerUUID, String trackNameWS) {
        if (playerUUID == null) return 0;
        String cleanTrack = trackNameWS.replaceAll("\\s+", "");

        // Finished runs are ordered by their official time; unfinished ones have
        // no meaningful total time, so they fall to the end of the board sorted
        // by checkpoints reached. The CASE guards keep a finished run's time from
        // being compared against a NULL for an unfinished one.
        String boardOrder =
            " finished DESC," +
            " CASE WHEN finished = 0 THEN checkpointsReached END DESC," +
            " CASE WHEN finished = 1 THEN " + DatabaseManager.officialTicksExpression("") + " END ASC," +
            " CASE WHEN finished = 1 THEN " + DatabaseManager.displayMillisExpression("") + " END ASC," +
            " bestTime ASC, created_at ASC, id ASC";

        String sql =
            "WITH player_bests AS (" +
            " SELECT t.*, ROW_NUMBER() OVER (PARTITION BY t.player_uuid ORDER BY" + boardOrder + ") AS player_rn" +
            " FROM fr_player_times t" +
            " WHERE LOWER(t.trackNameWS) = LOWER(?)" +
            "), ranked_bests AS (" +
            " SELECT player_uuid, DENSE_RANK() OVER (ORDER BY" + boardOrder + ") AS rank" +
            " FROM player_bests WHERE player_rn = 1" +
            ") SELECT rank FROM ranked_bests WHERE player_uuid = ? LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, cleanTrack);
                ps.setString(2, playerUUID.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        int rank = rs.getInt("rank");
                        return rs.wasNull() ? 0 : rank;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return 0;
    }

    public List<TrackRecord> getTopTimes(String trackName) {
        List<TrackRecord> topTimes = new ArrayList<>();
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql = """
            SELECT player_name, bestTime, checkpointsReached, finished, created_at,
                   official_ticks, display_millis, timing_source, run_id
            FROM (
                SELECT
                    t.player_name, t.bestTime, t.checkpointsReached, t.finished, t.created_at,
                    t.official_ticks, t.display_millis, t.timing_source, t.run_id,
                    ROW_NUMBER() OVER (
                        PARTITION BY t.player_uuid
                        ORDER BY
                            t.finished DESC,
                            CASE WHEN t.finished = 0 THEN t.checkpointsReached END DESC,
                            CASE WHEN t.finished = 1 THEN
                                COALESCE(t.official_ticks, ROUND(t.bestTime * 20)) END ASC,
                            CASE WHEN t.finished = 1 THEN
                                COALESCE(t.display_millis, ROUND(t.bestTime * 1000)) END ASC,
                            t.bestTime ASC,
                            t.created_at ASC,
                            t.id ASC
                    ) AS rn
                FROM fr_player_times t
                WHERE LOWER(t.trackNameWS) = LOWER(?)
            ) ranked
            WHERE rn = 1
            ORDER BY
                finished DESC,
                CASE WHEN finished = 0 THEN checkpointsReached END DESC,
                CASE WHEN finished = 1 THEN
                    COALESCE(official_ticks, ROUND(bestTime * 20)) END ASC,
                CASE WHEN finished = 1 THEN
                    COALESCE(display_millis, ROUND(bestTime * 1000)) END ASC,
                bestTime ASC,
                created_at ASC
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        OfficialTime officialTime = DatabaseManager.officialTimeFromResultSet(
                            rs,
                            "official_ticks",
                            "display_millis",
                            "timing_source",
                            "run_id"
                        );
                        topTimes.add(
                            new TrackRecord(
                                rs.getString("player_name"),
                                officialTime.getDisplaySeconds(),
                                rs.getInt("checkpointsReached"),
                                rs.getBoolean("finished"),
                                rs.getTimestamp("created_at") != null
                                    ? rs.getTimestamp("created_at").getTime()
                                    : 0L,
                                officialTime
                            )
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao carregar top times: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
        return topTimes;
    }

    public Double getBestTime(String trackName) {
        String sql =
            "SELECT bestTime FROM fr_player_times " +
            "WHERE LOWER(trackNameWS) = LOWER(?) AND finished = TRUE ORDER BY " +
            DatabaseManager.officialOrderBy("") + " LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) return rs.getDouble("bestTime");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /**
     * Returns a map of trackNameWS -> bestTime (WR) for ALL tracks in a single query.
     * The selected bestTime remains the legacy official time in seconds.
     */

    public Map<String, Double> getAllBestTimes() {
        Map<String, Double> bestTimes = new HashMap<>();
        String sql =
            "SELECT t.trackNameWS, " +
            "COALESCE(ranked.display_millis / 1000.0, ranked.bestTime) AS wr " +
            "FROM fr_tracks t " +
            "LEFT JOIN ( " +
            "SELECT p.trackNameWS, p.bestTime, p.display_millis, " +
            "ROW_NUMBER() OVER ( " +
            "PARTITION BY p.trackNameWS " +
            "ORDER BY " + DatabaseManager.officialOrderBy("p.") + " " +
            ") AS rn " +
            "FROM fr_player_times p " +
            "WHERE p.finished = TRUE " +
            ") ranked " +
            "ON LOWER(t.trackNameWS) = LOWER(ranked.trackNameWS) " +
            "AND ranked.rn = 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        String trackNameWS = rs.getString("trackNameWS");
                        double wr = rs.getDouble("wr");
                        if (!rs.wasNull()) {
                            bestTimes.put(trackNameWS.toLowerCase(), wr);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return bestTimes;
    }

    /**
     * Returns a map of trackNameWS -> PB for a single player across ALL tracks in one query.
     * The selected PB remains the legacy official time in seconds.
     */

    public Map<String, Double> getPlayerAllBestTimes(String playerName) {
        Map<String, Double> pbTimes = new HashMap<>();
        String sql =
            "SELECT ranked.trackNameWS, " +
            "COALESCE(ranked.display_millis / 1000.0, ranked.bestTime) AS pb " +
            "FROM ( " +
            "SELECT p.trackNameWS, p.bestTime, p.display_millis, " +
            "ROW_NUMBER() OVER ( " +
            "PARTITION BY p.trackNameWS " +
            "ORDER BY " + DatabaseManager.officialOrderBy("p.") + " " +
            ") AS rn " +
            "FROM fr_player_times p " +
            "WHERE p.player_name = ? AND p.finished = TRUE " +
            ") ranked " +
            "WHERE ranked.rn = 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, playerName);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        String trackNameWS = rs.getString("trackNameWS");
                        double pb = rs.getDouble("pb");
                        if (!rs.wasNull()) {
                            pbTimes.put(trackNameWS.toLowerCase(), pb);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return pbTimes;
    }

    public void resetPlayerTimes(
        String playerUUID,
        String trackNameWS
    ) {
        String trackNormalized = trackNameWS.replaceAll("\\s+", "");
        String sqlPlayerTimes =
            "DELETE FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?) AND player_uuid = ?";
        String sqlCheckpointTimes =
            "DELETE FROM fr_checkpoint_times WHERE LOWER(trackNameWS) = LOWER(?) AND player_uuid = ?";

        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement psPlayer = conn.prepareStatement(
                    sqlPlayerTimes
                )
            ) {
                psPlayer.setString(1, trackNormalized);
                psPlayer.setString(2, playerUUID);
                psPlayer.executeUpdate();
            }
            try (
                PreparedStatement psCheckpoint = conn.prepareStatement(
                    sqlCheckpointTimes
                )
            ) {
                psCheckpoint.setString(1, trackNormalized);
                psCheckpoint.setString(2, playerUUID);
                psCheckpoint.executeUpdate();
            }
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Tempos do jogador '" +
                        playerUUID +
                        "' na pista '" +
                        trackNormalized +
                        "' resetados."
                );
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro ao resetar tempos: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    public void clearCheckpointTimesForTrack(String trackName) {
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql =
            "DELETE FROM fr_checkpoint_times WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                int removed = ps.executeUpdate();
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[FormulaRacing] Tempos-de-checkpoint (delta) da pista '" +
                            trackWS +
                            "' limpos (" +
                            removed +
                            " registros)."
                    );
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro ao limpar checkpoint_times: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    public boolean deletePlayerBestTimeOnTrack(
        String trackName,
        String playerName
    ) {
        String trackWS = trackName.replaceAll("\\s+", "").toLowerCase();

        // We use rowid (SQLite-specific) to delete exactly the best entry
        String deleteSql = """
                DELETE FROM fr_player_times
                WHERE rowid IN (
                    SELECT rowid
                    FROM fr_player_times
                    WHERE trackNameWS = ? AND player_name = ?
                    ORDER BY finished DESC, checkpointsReached DESC, bestTime ASC
                    LIMIT 1
                )
            """;

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                ps.setString(1, trackWS);
                ps.setString(2, playerName);
                int rows = ps.executeUpdate();
                return rows > 0;
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro ao deletar melhor tempo: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean deletePlayerAllTimes(String playerName) {
        String sql = "DELETE FROM fr_player_times WHERE player_name = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerName);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean deleteAllTimes(
        String trackName,
        String player
    ) {
        boolean hasPlayer = (player != null && !player.isEmpty());
        String sql = hasPlayer
            ? "DELETE FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?) AND player_name = ?"
            : "DELETE FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                if (hasPlayer) ps.setString(2, player);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean resetAllTrackTimes(String trackNameWS) {
        String trackNormalized = trackNameWS.replaceAll("\\s+", "");
        String deletePlayerTimesSql =
            "DELETE FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?)";
        String sqlCheckpointTimes =
            "DELETE FROM fr_checkpoint_times WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement psPlayer = conn.prepareStatement(
                    deletePlayerTimesSql
                )
            ) {
                psPlayer.setString(1, trackNormalized);
                psPlayer.executeUpdate();
            }
            try (
                PreparedStatement psCheckpoint = conn.prepareStatement(
                    sqlCheckpointTimes
                )
            ) {
                psCheckpoint.setString(1, trackNormalized);
                psCheckpoint.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /* =======================================================
           MÉTODOS DE HOLOGRAMAS, ÍCONES E BOAT UTILS
======================================================= */

    public Integer getPlayerTimeId(
        String trackNameWS,
        UUID playerUUID,
        double bestTime
    ) throws SQLException {
        String sql =
            "SELECT id FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?) AND player_uuid = ? AND bestTime = ? LIMIT 1";

        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, trackNameWS.replaceAll("\\s+", ""));
            stmt.setString(2, playerUUID.toString());
            stmt.setDouble(3, bestTime);

            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("id");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
        return null;
    }

    public void saveFullTimeAsync(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int checkpointsReached
    ) {
        SchedulerHelper.runAsync(db.plugin, () -> {
            db.saveFullTime(
                playerUUID,
                playerName,
                trackName,
                time,
                checkpointsReached
            );
        });
    }

    public CompletableFuture<Object[]> getPlayerBestTimeAsync(
        String playerName,
        String trackName
    ) {
        CompletableFuture<Object[]> future = new CompletableFuture<>();
        SchedulerHelper.runAsync(db.plugin, () -> {
            future.complete(db.getPlayerBestTime(playerName, trackName));
        });
        return future;
    }

    public CompletableFuture<Integer> getPlayerRankAsync(
        UUID playerUUID,
        String trackNameWS
    ) {
        CompletableFuture<Integer> future = new CompletableFuture<>();
        SchedulerHelper.runAsync(db.plugin, () -> {
            future.complete(db.getPlayerRank(playerUUID, trackNameWS));
        });
        return future;
    }
}
