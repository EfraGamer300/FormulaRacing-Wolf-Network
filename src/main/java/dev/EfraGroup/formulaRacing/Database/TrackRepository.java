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

final class TrackRepository {
    private final DatabaseManager db;

    TrackRepository(DatabaseManager db) {
        this.db = db;
    }

    public void normalizeAllTrackNames() {
        db.plugin
            .getDebugManager()
            .logDatabaseOperation("========================================");
        db.plugin
            .getDebugManager()
            .logDatabaseOperation(
                "[MIGRAÇÃO] Iniciando normalização de trackNameWS..."
            );
        db.plugin
            .getDebugManager()
            .logDatabaseOperation("========================================");

        try {
            Connection conn = db.getOrConnect();

            // ========== STEP 1: Map all old and new trackNameWS ==========
            Map<String, String> trackNameMapping = new HashMap<>(); // old -> new

            String sqlSelect = "SELECT trackName, trackNameWS FROM fr_tracks";
            try (
                PreparedStatement ps = conn.prepareStatement(sqlSelect);
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) {
                    String trackName = rs.getString("trackName");
                    String oldTrackNameWS = rs.getString("trackNameWS");
                    String newTrackNameWS = oldTrackNameWS
                        .replaceAll("\\s+", "")
                        .toLowerCase();

                    if (!oldTrackNameWS.equals(newTrackNameWS)) {
                        trackNameMapping.put(oldTrackNameWS, newTrackNameWS);
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO] Mapeado: '" +
                                    oldTrackNameWS +
                                    "' -> '" +
                                    newTrackNameWS +
                                    "'"
                            );
                    }
                }
            }

            if (trackNameMapping.isEmpty()) {
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[MIGRAÇÃO] Nenhuma pista precisa ser normalizada. Tudo OK!"
                    );
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "========================================"
                    );
                return;
            }

            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Encontradas " +
                        trackNameMapping.size() +
                        " pistas para normalizar"
                );
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_tracks"
                );
            String sqlUpdateTracks =
                "UPDATE fr_tracks SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(sqlUpdateTracks)
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue()); // novo
                    ps.setString(2, entry.getKey()); // antigo
                    ps.executeUpdate();
                }
            }

            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_player_times"
                );
            String sqlUpdatePlayerTimes =
                "UPDATE fr_player_times SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(
                    sqlUpdatePlayerTimes
                )
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_player_times: " +
                                    updated +
                                    " registros atualizados para '" +
                                    entry.getValue() +
                                    "'"
                            );
                    }
                }
            }

            // ========== STEP 4: Update fr_checkpoint ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_checkpoint"
                );
            String sqlUpdateCheckpoint =
                "UPDATE fr_checkpoint SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(
                    sqlUpdateCheckpoint
                )
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_checkpoint: " +
                                    updated +
                                    " checkpoints atualizados"
                            );
                    }
                }
            }

            // ========== STEP 5: Update fr_checkpoint_times ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_checkpoint_times"
                );
            String sqlUpdateCheckpointTimes =
                "UPDATE fr_checkpoint_times SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(
                    sqlUpdateCheckpointTimes
                )
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_checkpoint_times: " +
                                    updated +
                                    " tempos de checkpoint atualizados"
                            );
                    }
                }
            }

            // ========== STEP 6: Update fr_boatutils ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_boatutils"
                );
            String sqlUpdateBoatUtils =
                "UPDATE fr_boatutils SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(sqlUpdateBoatUtils)
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_boatutils: " +
                                    updated +
                                    " configurações atualizadas"
                            );
                    }
                }
            }

            // ========== STEP 7: Update fr_grid_positions ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_grid_positions"
                );
            String sqlUpdateGrid =
                "UPDATE fr_grid_positions SET trackNameWS = ? WHERE trackNameWS = ?";
            try (PreparedStatement ps = conn.prepareStatement(sqlUpdateGrid)) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_grid_positions: " +
                                    updated +
                                    " posições de grid atualizadas"
                            );
                    }
                }
            }

            // ========== STEP 8: Update fr_cameras ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_cameras"
                );
            String sqlUpdateCameras =
                "UPDATE fr_cameras SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(sqlUpdateCameras)
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_cameras: " +
                                    updated +
                                    " câmeras atualizadas"
                            );
                    }
                }
            }

            // ========== STEP 8.5: Update fr_track_finish_positions ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_track_finish_positions"
                );
            String sqlUpdateFinishPos =
                "UPDATE fr_track_finish_positions SET trackNameWS = ? WHERE trackNameWS = ?";
            try (
                PreparedStatement ps = conn.prepareStatement(sqlUpdateFinishPos)
            ) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_track_finish_positions: " +
                                    updated +
                                    " posições atualizadas"
                            );
                    }
                }
            }

            // ========== STEP 9: Update fr_timetrial_duels ==========
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Atualizando tabela: fr_timetrial_duels"
                );
            String sqlUpdateDuels =
                "UPDATE fr_timetrial_duels SET trackNameWS = ? WHERE trackNameWS = ?";
            try (PreparedStatement ps = conn.prepareStatement(sqlUpdateDuels)) {
                for (Map.Entry<
                    String,
                    String
                > entry : trackNameMapping.entrySet()) {
                    ps.setString(1, entry.getValue());
                    ps.setString(2, entry.getKey());
                    int updated = ps.executeUpdate();
                    if (updated > 0) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[MIGRAÇÃO]   ✅ fr_timetrial_duels: " +
                                    updated +
                                    " duelos atualizados"
                            );
                    }
                }
            }

            // ========== STEP 10: Update fr_events (if trackNameWS column exists) ==========
            try {
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[MIGRAÇÃO] Atualizando tabela: fr_events"
                    );
                String sqlUpdateEvents =
                    "UPDATE fr_events SET trackNameWS = ? WHERE trackNameWS = ?";
                try (
                    PreparedStatement ps = conn.prepareStatement(
                        sqlUpdateEvents
                    )
                ) {
                    for (Map.Entry<
                        String,
                        String
                    > entry : trackNameMapping.entrySet()) {
                        ps.setString(1, entry.getValue());
                        ps.setString(2, entry.getKey());
                        int updated = ps.executeUpdate();
                        if (updated > 0) {
                            db.plugin
                                .getDebugManager()
                                .logDatabaseOperation(
                                    "[MIGRAÇÃO]   ✅ fr_events: " +
                                        updated +
                                        " eventos atualizados"
                                );
                        }
                    }
                }
            } catch (SQLException e) {
                // Column trackNameWS may not exist in fr_events
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[MIGRAÇÃO]   ⚠️ fr_events: tabela não tem trackNameWS (OK)"
                    );
            }

            // ========== STEPS 11-16: tabelas extra que também referenciam a pista ==========
            db.normalizeTrackColumn(conn, "fr_track_medals", "trackNameWS", trackNameMapping, "fr_track_medals");
            db.normalizeTrackColumn(conn, "fr_player_medals", "trackNameWS", trackNameMapping, "fr_player_medals");
            db.normalizeTrackColumn(conn, "fr_qualigrid_positions", "trackNameWS", trackNameMapping, "fr_qualigrid_positions");
            db.normalizeTrackColumn(conn, "fr_pit_lanes", "trackNameWS", trackNameMapping, "fr_pit_lanes");
            db.normalizeTrackColumn(conn, "fr_gimmicks", "trackNameWS", trackNameMapping, "fr_gimmicks");
            db.normalizeTrackColumn(conn, "fr_timetrial_duels_checkpoint_times", "trackNameWS", trackNameMapping, "fr_timetrial_duels_checkpoint_times");

            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "========================================"
                );
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("[MIGRAÇÃO] ✅ CONCLUÍDA COM SUCESSO!");
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Total de pistas normalizadas: " +
                        trackNameMapping.size()
                );
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] Todas as tabelas foram atualizadas!"
                );
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "========================================"
                );
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[MIGRAÇÃO] ❌ ERRO CRÍTICO: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    /**
     * Normaliza uma coluna de pista ({@code trackNameWS}) numa tabela durante a
     * migração de arranque. Ignora tabelas inexistentes.
     */

    int normalizeTrackColumn(
            Connection conn,
            String table,
            String column,
            Map<String, String> mapping,
            String label) {
        int total = 0;
        String sql =
            "UPDATE " + table + " SET " + column + " = ? WHERE LOWER(" + column + ") = LOWER(?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Map.Entry<String, String> entry : mapping.entrySet()) {
                ps.setString(1, entry.getValue());
                ps.setString(2, entry.getKey());
                total += ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation(
                "[MIGRAÇÃO]   ⚠️ " + label + ": " + e.getMessage()
            );
            return 0;
        }
        if (total > 0) {
            db.plugin.getDebugManager().logDatabaseOperation(
                "[MIGRAÇÃO]   ✅ " + label + ": " + total + " registos atualizados"
            );
        }
        return total;
    }

    /**
     * Busca o nome da pista vinculada a um Duelo específico
     */

    public String getTrackNameFromDuelId(int duelId) {
        String sql = "SELECT trackNameWS FROM fr_timetrial_duels WHERE id = ?";
        try (PreparedStatement ps = db.connection.prepareStatement(sql)) {
            ps.setInt(1, duelId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("trackNameWS");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDuelSystem(
                    "[DB] Erro ao buscar track do duelo " +
                        duelId +
                        ": " +
                        e.getMessage()
                );
        }
        return null;
    }

    /**
     * Renomeia uma pista em TODAS as tabelas do banco de dados (comparação
     * case-insensitive, já que o trackNameWS é sempre guardado em minúsculas).
     * Atualiza fr_tracks, fr_player_times, fr_checkpoint, fr_checkpoint_times,
     * fr_boatutils, fr_grid_positions, fr_cameras, fr_track_finish_positions,
     * fr_timetrial_duels, fr_events, fr_regions, fr_drs, fr_pit_stops,
     * fr_holograms, fr_laps, fr_track_medals, fr_player_medals,
     * fr_qualigrid_positions, fr_pit_lanes, fr_gimmicks e
     * fr_timetrial_duels_checkpoint_times.
     *
     * <p>Ficheiros em disco (ghosts, medalhas, gimmicks, linhas de IA), configs,
     * hologramas e caches são tratados por
     * {@code TrackEditorCommand#renameExternalReferences}.
     *
     * @param oldName Nome antigo da pista (trackName original com espaços)
     * @param newName Novo nome da pista (trackName original com espaços)
     * @return true se a renomeação foi bem-sucedida
     */

    public boolean renameTrack(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.equals(newName)) return false;

        // trackNameWS is always stored lowercased (see createTrack), so normalise
        // the new value the same way and match case-insensitively everywhere.
        String oldNameWS = oldName.replaceAll("\\s+", "");
        String newNameWS = newName.replaceAll("\\s+", "").toLowerCase();

        db.plugin.getDebugManager().logDatabaseOperation(
                "[RENAME] Renomeando pista '" + oldName + "' -> '" + newName + "'");

        Connection conn = null;
        try {
            conn = db.getOrConnect();
            conn.setAutoCommit(false);

            int totalUpdated = 0;

            // 0. Desduplica as variantes de caixa do trackNameWS desta pista.
            // As PRIMARY KEY que incluem trackNameWS comparam TEXT de forma case-sensitive,
            // mas o trackNameWS nem sempre é gravado em minúsculas (createTrack grava em
            // minúsculas, saveCheckpointTimes gravava como vinha do jogador). Assim
            // "PoraoDoGaber" e "poraodogaber" coexistiam em linhas distintas, que colidiam
            // assim que os UPDATEs abaixo normalizavam ambas para minúsculas.
            db.dedupeTrackCaseVariants(conn, oldNameWS);

            // 1. fr_tracks
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_tracks SET trackName = ?, trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newName);
                ps.setString(2, newNameWS);
                ps.setString(3, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) {
                    db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_tracks: " + r + " registo(s)");
                    totalUpdated += r;
                }
            }

            // 2. fr_player_times
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_player_times SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_player_times: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 3. fr_checkpoint
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_checkpoint SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_checkpoint: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 4. fr_checkpoint_times
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_checkpoint_times SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_checkpoint_times: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 5. fr_boatutils
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_boatutils SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_boatutils: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 6. fr_grid_positions
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_grid_positions SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_grid_positions: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 7. fr_cameras
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_cameras SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_cameras: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 8. fr_track_finish_positions
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_track_finish_positions SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_track_finish_positions: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 9. fr_timetrial_duels
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_timetrial_duels SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_timetrial_duels: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 10. fr_events
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_events SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_events: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                // fr_events may not have trackNameWS column in older schemas
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_events: coluna trackNameWS não encontrada");
            }

            // 11. fr_regions
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_regions SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_regions: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 12. fr_drs
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_drs SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_drs: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 13. fr_pit_stops
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_pit_stops SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_pit_stops: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 14. fr_holograms
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_holograms SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_holograms: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                // fr_holograms may not exist
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_holograms: tabela não encontrada");
            }

            // 15. fr_laps
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_laps SET tracknameWS = ? WHERE LOWER(tracknameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_laps: " + r + " registo(s)");
                totalUpdated += r;
            }

            // 16. fr_track_medals (metas de medalha da pista)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_track_medals SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_track_medals: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_track_medals: tabela não encontrada");
            }

            // 17. fr_player_medals (medalhas conquistadas pelos jogadores)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_player_medals SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_player_medals: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_player_medals: tabela não encontrada");
            }

            // 18. fr_qualigrid_positions (grid de qualificação)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_qualigrid_positions SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_qualigrid_positions: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_qualigrid_positions: tabela não encontrada");
            }

            // 19. fr_pit_lanes (faixas de pit lane)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_pit_lanes SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_pit_lanes: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_pit_lanes: tabela não encontrada");
            }

            // 20. fr_gimmicks (definições de gimmick gravadas na DB)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_gimmicks SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_gimmicks: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_gimmicks: tabela não encontrada");
            }

            // 21. fr_timetrial_duels_checkpoint_times (checkpoints de duelo)
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE fr_timetrial_duels_checkpoint_times SET trackNameWS = ? WHERE LOWER(trackNameWS) = LOWER(?)")) {
                ps.setString(1, newNameWS);
                ps.setString(2, oldNameWS);
                int r = ps.executeUpdate();
                if (r > 0) db.plugin.getDebugManager().logDatabaseOperation("  ✅ fr_timetrial_duels_checkpoint_times: " + r + " registo(s)");
                totalUpdated += r;
            } catch (SQLException e) {
                db.plugin.getDebugManager().logDatabaseOperation("  ⚠️ fr_timetrial_duels_checkpoint_times: tabela não encontrada");
            }

            conn.commit();

            db.plugin.getDebugManager().logDatabaseOperation(
                    "[RENAME] ✅ Renomeação concluída! Total de registos atualizados: " + totalUpdated);

            // Os ficheiros em disco (ghosts, medalhas, gimmicks, linhas de IA), os
            // ficheiros de config, os hologramas e as caches em memória são tratados
            // pelo TrackEditorCommand.renameExternalReferences. Aqui só mexemos no banco.
            return true;

        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation(
                    "[RENAME] ❌ Erro: " + e.getMessage());
            if (conn != null) {
                try {
                    conn.rollback();
                    db.plugin.getDebugManager().logDatabaseOperation("[RENAME] ↻ Transaction rolled back.");
                } catch (SQLException rollbackEx) {
                    db.plugin.getDebugManager().logDatabaseOperation(
                            "[RENAME] ❌ Rollback failed: " + rollbackEx.getMessage());
                }
            }
            db.handleSqlError(e);
            return false;
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                } catch (SQLException ignored) {}
            }
        }
    }

    /**
     * Colapsa as variantes de caixa do trackNameWS de uma pista numa só, antes de o
     * renomeTrack normalizar o nome para minúsculas em todas as tabelas.
     *
     * <p>As PRIMARY KEY e UNIQUE que incluem {@code trackNameWS} comparam TEXT de forma
     * case-sensitive, enquanto o resto do plugin trata o nome de forma case-insensitive.
     * Guardar "PoraoDoGaber" e "poraodogaber" em linhas distintas é legal no SQLite, mas
     * as duas colidem assim que o mesmo UPDATE as normaliza para minúsculas.
     *
     * <p>A ordem importa: primeiro são apagadas as linhas duplicadas (um DELETE nunca
     * viola a própria constraint), só depois o trackNameWS é posto em minúsculas. Entre
     * as duplicatas sobrevive a que tem o nome ainda por normalizar, por ser a que
     * corresponde à pista tal como foi configurada; havendo várias, a mais antiga. Uma
     * falha por tabela é ignorada para não abortar a renomeação.
     */

    void dedupeTrackCaseVariants(Connection conn, String trackNameWS) {
        if (trackNameWS == null || trackNameWS.isBlank()) return;

        // Tabelas onde o trackNameWS é a única chave.
        String[] singleKeyTables = {
            "fr_boatutils", "fr_pit_stops", "fr_holograms"
        };
        // Tabelas com chave composta, mapeadas às restantes colunas da constraint.
        String[][] compositeKeyTables = {
            {"fr_checkpoint_times", "player_uuid, checkpointId"},
            {"fr_timetrial_duels_checkpoint_times", "player_uuid, checkpointId"},
            {"fr_track_finish_positions", "position"},
            {"fr_track_medals", "medal"},
            {"fr_player_medals", "player_uuid, medal"},
            {"fr_pit_lanes", "pitId"},
            {"fr_grid_positions", "id, positionIndex"},
            {"fr_qualigrid_positions", "id, positionIndex"},
            {"fr_gimmicks", "name"},
        };

        for (String table : singleKeyTables) {
            db.dedupeAndNormaliseTable(conn, table, new String[0], trackNameWS);
        }
        for (String[] spec : compositeKeyTables) {
            db.dedupeAndNormaliseTable(conn, spec[0], spec[1].split(","), trackNameWS);
        }
    }

    /**
     * Apaga de {@code table} as linhas duplicadas que só diferem na caixa do
     * trackNameWS e depois normaliza o nome da pista para minúsculas.
     *
     * @param otherKeyColumns restantes colunas da constraint; vazio quando a chave é
     *                        apenas o trackNameWS
     */

    void dedupeAndNormaliseTable(
            Connection conn, String table, String[] otherKeyColumns, String trackNameWS) {
        StringBuilder sameKey = new StringBuilder();
        for (String column : otherKeyColumns) {
            sameKey.append(" AND t2.").append(column.trim()).append(" IS t.").append(column.trim());
        }

        // Para cada linha, remove-a se não for a que sobrevive dentro do seu próprio
        // grupo: o nome por normalizar tem prioridade, depois a linha mais antiga.
        String deleteSql =
            "DELETE FROM " + table + " AS t "
            + "WHERE LOWER(t.trackNameWS) = LOWER(?) AND t.rowid NOT IN ("
            + "  SELECT t2.rowid FROM " + table + " AS t2 "
            + "  WHERE LOWER(t2.trackNameWS) = LOWER(?)" + sameKey + " "
            + "  ORDER BY (t2.trackNameWS <> LOWER(t2.trackNameWS)) DESC, t2.rowid ASC LIMIT 1)";
        try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
            ps.setString(1, trackNameWS);
            ps.setString(2, trackNameWS);
            db.logRenameFix(table, "duplicata(s) removida(s)", ps.executeUpdate());
        } catch (SQLException e) {
            db.logRenameSkip(table, e);
            return;
        }

        // Já não há duplicados, por isso normalizar é seguro.
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE " + table + " SET trackNameWS = LOWER(trackNameWS) WHERE LOWER(trackNameWS) = LOWER(?)")) {
            ps.setString(1, trackNameWS);
            db.logRenameFix(table, "variante(s) normalizada(s)", ps.executeUpdate());
        } catch (SQLException e) {
            db.logRenameSkip(table, e);
        }
    }

    void logRenameFix(String table, String what, int affected) {
        if (affected > 0) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("  🔧 " + table + ": " + affected + " " + what);
        }
    }

    void logRenameSkip(String table, SQLException e) {
        db.plugin
            .getDebugManager()
            .logDatabaseOperation("  ⚠️ " + table + ": " + e.getMessage());
    }

    /**
     * Busca o idioma do jogador diretamente do banco de dados.
     * @param uuid UUID do jogador.
     * @return Código da língua ou o padrão definido na config.
     */

    public boolean createTrack(
        String trackName,
        Location spawnLocation,
        String ownerName,
        String ownerUuid
    ) {
        String trackNameWS = trackName.replaceAll("\\s+", "").toLowerCase();
        String sqlTrack =
            "INSERT INTO fr_tracks (trackName, trackNameWS, uuid, creatorName, creatorUUID, " +
            "spawnPoint_x, spawnPoint_y, spawnPoint_z, spawnPoint_yaw, spawnPoint_pitch, worldName, open) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        String sqlBoatUtils =
            "INSERT INTO fr_boatutils (trackNameWS, stepHeight, defaultSlipperiness, fallDamage, " +
            "waterElevation, airControl, jumpForce, gravity, yawAcceleration, forwardAcceleration, " +
            "backwardAcceleration, turningForwardAcceleration, allowAccelerationStacking, underwaterControl, " +
            "surfaceWaterControl, coyoteTime, waterJumping, swimForce, collisionMode, " +
            "airStepping, tenStepInterpolation, collisionResolution, walltapMultiplier, jumps, scale, " +
            "stepUpSlipperiness, fixDoubleWaterElevation, lateralSlipperiness, brakeSlipperiness, " +
            "multiStepping, maxSpeed, maxSpeedResistance, honeyCompatibility) " +
            "VALUES (?, 0.0, 0.6, 1, 0, 0, 0.0, -0.03999999910593033, 1.0, 0.04, 0.005, 0.005, 1, 0, 0, 0, 0, 0.0, 0, 0, 0, 5, " +
            "0.0, 1, 1.0, 1.0, 0, 1.0, 1.0, 0, -1.0, 0.0, 0) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET " +
            "stepHeight = excluded.stepHeight, " +
            "defaultSlipperiness = excluded.defaultSlipperiness, " +
            "fallDamage = excluded.fallDamage, " +
            "waterElevation = excluded.waterElevation, " +
            "airControl = excluded.airControl, " +
            "jumpForce = excluded.jumpForce, " +
            "gravity = excluded.gravity, " +
            "yawAcceleration = excluded.yawAcceleration, " +
            "forwardAcceleration = excluded.forwardAcceleration, " +
            "backwardAcceleration = excluded.backwardAcceleration, " +
            "turningForwardAcceleration = excluded.turningForwardAcceleration, " +
            "allowAccelerationStacking = excluded.allowAccelerationStacking, " +
            "underwaterControl = excluded.underwaterControl, " +
            "surfaceWaterControl = excluded.surfaceWaterControl, " +
            "coyoteTime = excluded.coyoteTime, " +
            "waterJumping = excluded.waterJumping, " +
            "swimForce = excluded.swimForce, " +
            "collisionMode = excluded.collisionMode, " +
            "airStepping = excluded.airStepping, " +
            "tenStepInterpolation = excluded.tenStepInterpolation, " +
            "collisionResolution = excluded.collisionResolution, " +
            "walltapMultiplier = excluded.walltapMultiplier, " +
            "jumps = excluded.jumps, " +
            "scale = excluded.scale, " +
            "stepUpSlipperiness = excluded.stepUpSlipperiness, " +
            "fixDoubleWaterElevation = excluded.fixDoubleWaterElevation, " +
            "lateralSlipperiness = excluded.lateralSlipperiness, " +
            "brakeSlipperiness = excluded.brakeSlipperiness, " +
            "multiStepping = excluded.multiStepping, " +
            "maxSpeed = excluded.maxSpeed, " +
            "maxSpeedResistance = excluded.maxSpeedResistance, " +
            "honeyCompatibility = excluded.honeyCompatibility";

        try {
            Connection conn = db.getOrConnect();
            conn.setAutoCommit(false); // Start transaction to ensure integrity

            try {
                try (PreparedStatement ps = conn.prepareStatement(sqlTrack)) {
                    ps.setString(1, trackName);
                    ps.setString(2, trackNameWS);
                    ps.setString(3, UUID.randomUUID().toString());
                    ps.setString(4, ownerName);
                    ps.setString(5, ownerUuid);
                    ps.setDouble(6, spawnLocation.getX());
                    ps.setDouble(7, spawnLocation.getY());
                    ps.setDouble(8, spawnLocation.getZ());
                    ps.setFloat(9, spawnLocation.getYaw());
                    ps.setFloat(10, spawnLocation.getPitch());
                    ps.setString(11, spawnLocation.getWorld().getName());
                    ps.setBoolean(12, false);
                    ps.executeUpdate();
                }

                try (
                    PreparedStatement ps2 = conn.prepareStatement(sqlBoatUtils)
                ) {
                    ps2.setString(1, trackNameWS);
                    ps2.executeUpdate();
                }

                conn.commit();
                return true;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public Location deleteTrack(String trackName) {
        Location hologramLocation = null;
        String trackNameWS = trackName.replaceAll("\\s+", "");

        // Organized deletion queries
        String selectHologramSql =
            "SELECT world, x, y, z FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)";
        String[] deleteSqls = {
            "DELETE FROM fr_heats WHERE roundId IN (SELECT id FROM fr_rounds WHERE eventId IN (SELECT id FROM fr_events WHERE LOWER(trackNameWS) = LOWER(?)))",
            "DELETE FROM fr_rounds WHERE eventId IN (SELECT id FROM fr_events WHERE LOWER(trackNameWS) = LOWER(?))",
            "DELETE FROM fr_regions WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_player_times WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_checkpoint_times WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_events WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)",
            "DELETE FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)",
        };

        try {
            Connection conn = db.getOrConnect();
            conn.setAutoCommit(false); // Start atomic transaction

            // 1. Fetch hologram before deleting
            try (
                PreparedStatement ps = conn.prepareStatement(selectHologramSql)
            ) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        World world = Bukkit.getWorld(rs.getString("world"));
                        if (world != null) {
                            hologramLocation = new Location(
                                world,
                                rs.getDouble("x"),
                                rs.getDouble("y"),
                                rs.getDouble("z")
                            );
                        }
                    }
                }
            }

            // 2. Execute cascade deletions
            for (String sql : deleteSqls) {
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, trackNameWS);
                    ps.executeUpdate();
                }
            }

            conn.commit();
            db.clearCheckpointsCache(trackNameWS); // Added
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Pista '" + trackName + "' deletada completamente."
                );
        } catch (SQLException e) {
            try {
                if (db.connection != null) db.connection.rollback();
            } catch (SQLException ex) {}
            db.handleSqlError(e);
        } finally {
            try {
                if (db.connection != null) db.connection.setAutoCommit(true);
            } catch (SQLException ex) {}
        }
        return hologramLocation;
    }

    public java.util.Set<String> getTracksPlayedByPlayer(UUID playerUUID) {
        java.util.Set<String> tracks = new java.util.HashSet<>();
        if (playerUUID == null) {
            return tracks;
        }
        String sql = "SELECT DISTINCT LOWER(trackNameWS) AS t FROM fr_player_times WHERE player_uuid = ?";
        try (PreparedStatement ps = db.getOrConnect().prepareStatement(sql)) {
            ps.setString(1, playerUUID.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String t = rs.getString("t");
                    if (t != null) {
                        tracks.add(t.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return tracks;
    }

    public List<String> getAllTracks() {
        List<String> tracks = new ArrayList<>();
        try {
            Connection conn = db.getOrConnect();
            // ✅ Fetch ORIGINAL trackName instead of trackNameWS
            try (
                PreparedStatement ps = conn.prepareStatement(
                    "SELECT trackName FROM fr_tracks"
                );
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) tracks.add(rs.getString("trackName"));
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return tracks;
    }

    public boolean setTrackTags(String trackName, List<String> tags) {
        String sql = "UPDATE fr_tracks SET TAGS = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackTagsColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, String.join("\n", tags));
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                boolean updated = ps.executeUpdate() > 0;
                if (updated && db.trackTagsCache != null) {
                    db.trackTagsCache.put(
                        trackName.replaceAll("\\s+", "").toLowerCase(),
                        new ArrayList<>(tags)
                    );
                }
                return updated;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public List<String> getTrackTags(String trackName) {
        // Parity with TimingSystem PR #207: read all tags once instead of one
        // query per track. Unknown keys trigger a single bulk refresh.
        String key = trackName.replaceAll("\\s+", "").toLowerCase();
        if (db.trackTagsCache == null || !db.trackTagsCache.containsKey(key)) {
            db.getAllTrackTags();
        }
        return new ArrayList<>(db.trackTagsCache.getOrDefault(key, Collections.emptyList()));
    }

    public Map<String, List<String>> getAllTrackTags() {
        Map<String, List<String>> trackTags = new LinkedHashMap<>();
        String sql = "SELECT trackNameWS, TAGS FROM fr_tracks";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackTagsColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String storedTags = rs.getString("TAGS");
                    List<String> tags = new ArrayList<>();
                    if (storedTags != null && !storedTags.isBlank()) {
                        tags.addAll(Arrays.stream(storedTags.split("\\R"))
                            .map(String::trim)
                            .filter(tag -> !tag.isEmpty())
                            .toList());
                    }
                    trackTags.put(rs.getString("trackNameWS").toLowerCase(), tags);
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        db.trackTagsCache = new LinkedHashMap<>(trackTags);
        return trackTags;
    }

    public boolean addTrackTag(String trackName, String tag) {
        List<String> tags = db.getTrackTags(trackName);
        String normalizedTag = tag.trim();
        if (normalizedTag.isEmpty()) {
            return false;
        }
        for (String existingTag : tags) {
            if (existingTag.equalsIgnoreCase(normalizedTag)) {
                return false;
            }
        }
        tags.add(normalizedTag);
        return db.setTrackTags(trackName, tags);
    }

    public boolean removeTrackTag(String trackName, String tag) {
        List<String> tags = db.getTrackTags(trackName);
        String normalizedTag = tag.trim();
        boolean removed = tags.removeIf(existingTag -> existingTag.equalsIgnoreCase(normalizedTag));
        return removed && db.setTrackTags(trackName, tags);
    }

    public boolean resetTrackTags(String trackName) {
        return db.setTrackTags(trackName, Collections.emptyList());
    }

    public List<String> getTrackContributors(String trackName) {
        String sql = "SELECT contributors FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackContributorsColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return new ArrayList<>();
                    }
                    String stored = rs.getString("contributors");
                    if (stored == null || stored.isBlank()) {
                        return new ArrayList<>();
                    }
                    return new ArrayList<>(Arrays.stream(stored.split("\\R"))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .toList());
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return new ArrayList<>();
        }
    }

    public boolean setTrackContributors(String trackName, List<String> contributors) {
        String sql = "UPDATE fr_tracks SET contributors = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackContributorsColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, String.join("\n", contributors));
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean addTrackContributor(String trackName, String uuid) {
        List<String> contributors = db.getTrackContributors(trackName);
        String normalized = uuid.trim();
        if (normalized.isEmpty()) {
            return false;
        }
        for (String existing : contributors) {
            if (existing.equalsIgnoreCase(normalized)) {
                return false;
            }
        }
        contributors.add(normalized);
        return db.setTrackContributors(trackName, contributors);
    }

    public boolean removeTrackContributor(String trackName, String uuid) {
        List<String> contributors = db.getTrackContributors(trackName);
        String normalized = uuid.trim();
        boolean removed = contributors.removeIf(existing -> existing.equalsIgnoreCase(normalized));
        return removed && db.setTrackContributors(trackName, contributors);
    }

    public boolean resetTrackContributors(String trackName) {
        return db.setTrackContributors(trackName, Collections.emptyList());
    }

    public boolean setTrackMinVersion(String trackName, String minVersion) {
        String sql = "UPDATE fr_tracks SET minVersion = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackMinVersionColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                if (minVersion == null) {
                    ps.setNull(1, java.sql.Types.VARCHAR);
                } else {
                    ps.setString(1, minVersion);
                }
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public String getTrackMinVersion(String trackName) {
        String sql = "SELECT minVersion FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackMinVersionColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString("minVersion");
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean setTrackGridsPerRow(String trackName, int gridsPerRow) {
        String sql = "UPDATE fr_tracks SET gridsPerRow = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackGridsPerRowColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, Math.max(0, gridsPerRow));
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public int getTrackGridsPerRow(String trackName) {
        String sql = "SELECT gridsPerRow FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackGridsPerRowColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("gridsPerRow");
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return 0;
    }

    public boolean setTrackDifficulty(String trackName, String difficulty) {
        String sql = "UPDATE fr_tracks SET DIFFICULTY = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackDifficultyColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, difficulty.trim());
                ps.setString(2, trackName.replaceAll("\\s+", ""));
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public String getTrackDifficulty(String trackName) {
        String sql = "SELECT DIFFICULTY FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackDifficultyColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String difficulty = rs.getString("DIFFICULTY");
                        return difficulty == null ? "" : difficulty;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return "";
    }

    public Map<String, String> getAllTrackDifficulties() {
        Map<String, String> difficulties = new LinkedHashMap<>();
        String sql = "SELECT trackNameWS, DIFFICULTY FROM fr_tracks";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackDifficultyColumn(conn);
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    difficulties.put(
                        rs.getString("trackNameWS").toLowerCase(),
                        rs.getString("DIFFICULTY")
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return difficulties;
    }

    public Map<String, TrackIconData> getAllTrackIconData() {
        Map<String, TrackIconData> iconData = new LinkedHashMap<>();
        String sql = "SELECT trackNameWS, icon_name, icon_amount, icon_meta FROM fr_tracks";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String trackKey = rs.getString("trackNameWS");
                    String iconName = rs.getString("icon_name");
                    int amount = rs.getInt("icon_amount");
                    String meta = rs.getString("icon_meta");
                    iconData.put(
                        trackKey.toLowerCase(),
                        new TrackIconData(iconName != null ? iconName : "PAPER", amount < 1 ? 1 : amount, meta)
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return iconData;
    }

    public Map<String, Integer> getAllTrackTimeCounts() {
        Map<String, Integer> timeCounts = new LinkedHashMap<>();
        String sql =
            "SELECT LOWER(trackNameWS) AS trackKey, COUNT(*) AS totalTimes " +
            "FROM fr_player_times GROUP BY LOWER(trackNameWS)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    timeCounts.put(rs.getString("trackKey"), rs.getInt("totalTimes"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return timeCounts;
    }

    /**
     * Verifica se uma pista existe no banco de dados (normalizado).
     * @param trackName Nome da pista (com ou sem espaços)
     * @return true se a pista existir
     */

    public boolean isTrackExists(String trackName) {
        if (trackName == null || trackName.isBlank()) return false;
        String sql =
            "SELECT 1 FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }

    /**
     * Obtém o tempo recorde (menor tempo) de uma pista.
     * Usado para validar tempo limite mínimo em duelos.
     *
     * @param trackName Nome da pista
     * @return O menor tempo registrado na pista, ou null se não houver tempos
     */

    public Double getTrackRecord(String trackName) {
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql =
            "SELECT MIN(bestTime) AS record FROM fr_player_times " +
            "WHERE LOWER(trackNameWS) = LOWER(?) AND finished = 1";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        double record = rs.getDouble("record");
                        // Returns null if there's no record (0.0 value from MIN in SQL when there's no data)
                        return record > 0 ? record : null;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public Map<String, String> getTrackRankTimes(String trackName) {
        Map<String, String> ranks = new LinkedHashMap<>();
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql = """
            SELECT player_name, bestTime
            FROM (
                SELECT player_name, bestTime, ROW_NUMBER() OVER (PARTITION BY player_uuid ORDER BY finished DESC, bestTime ASC) as rn
                FROM fr_player_times
                WHERE LOWER(trackNameWS) = LOWER(?) AND finished = TRUE
            ) t
            WHERE rn = 1
            ORDER BY bestTime ASC
            LIMIT 3
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    String[] medals = { "gold", "silver", "bronze" };
                    int i = 0;
                    while (rs.next() && i < medals.length) {
                        ranks.put(medals[i++], String.valueOf(rs.getDouble("bestTime")));
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return ranks;
    }

    /* =======================================================
          TRACK MEDALS (fr_track_medals)
====================================================== */

    /**
     * Define o tempo de uma medalha de uma pista (upsert).
     *
     * @param trackNameWS nome da pista normalizado (sem espaços, lowercase recomendado)
     * @param medalType   tipo da medalha (saphira/netherite/diamond/gold/silver/bronze)
     * @param timeSeconds tempo em segundos
     * @return true se salvou com sucesso
     */

    public boolean setTrackIcon(
        String trackName,
        String iconName
    ) {
        return db.setTrackIcon(trackName, iconName, 1, null);
    }

    public boolean setTrackIcon(
        String trackName,
        String iconName,
        int amount,
        String iconMeta
    ) {
        String sql =
            "UPDATE fr_tracks SET icon_name = ?, icon_amount = ?, icon_meta = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, iconName);
                ps.setInt(2, Math.max(1, amount));
                if (iconMeta != null && !iconMeta.isEmpty()) {
                    ps.setString(3, iconMeta);
                } else {
                    ps.setNull(3, java.sql.Types.VARCHAR);
                }
                ps.setString(4, trackName.replaceAll("\\s+", ""));
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean setTrackSpawn(
        String trackName,
        Location location
    ) {
        if (trackName == null || location == null) return false;
        String sql =
            "UPDATE fr_tracks SET worldName = ?, spawnPoint_x = ?, spawnPoint_y = ?, spawnPoint_z = ?, " +
            "spawnPoint_yaw = ?, spawnPoint_pitch = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, location.getWorld().getName());
                ps.setDouble(2, location.getX());
                ps.setDouble(3, location.getY());
                ps.setDouble(4, location.getZ());
                ps.setFloat(5, location.getYaw());
                ps.setFloat(6, location.getPitch());
                ps.setString(7, trackName.replaceAll("\\s+", "").toLowerCase());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public String getTrackOwner(String trackNameWS) {
        String sql =
            "SELECT creatorName FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getString("creatorName");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean setTrackOwner(
        String trackNameWS,
        String newOwnerName
    ) {
        // We use REPLACE to remove spaces and LOWER to ignore case
        // The first argument of REPLACE is the column, the second is the ' ' character and the third is empty ''
        String sql =
            "UPDATE fr_tracks SET creatorName = ? WHERE REPLACE(LOWER(trackNameWS), ' ', '') = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, newOwnerName);

                // We also remove spaces from the argument the player typed
                String cleanedTrackName = trackNameWS
                    .replace(" ", "")
                    .toLowerCase(Locale.ROOT);
                ps.setString(2, cleanedTrackName);

                int affectedRows = ps.executeUpdate();

                if (affectedRows > 0) {
                    return true;
                } else {
                    db.plugin
                        .getLogger()
                        .warning(
                            "[SQLite] Pista '" +
                                trackNameWS +
                                "' não encontrada (mesmo ignorando espaços/letras)."
                        );
                    return false;
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public Map<String, TrackData> getAllTracksWithData() {
        Map<String, TrackData> trackDataMap = new HashMap<>();
        String sql =
            "SELECT trackName, trackNameWS, worldName, spawnPoint_x, spawnPoint_y, spawnPoint_z, " +
            "spawnPoint_yaw, spawnPoint_pitch, creatorName, icon_name, game_time, open, minVersion FROM fr_tracks";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackMinVersionColumn(conn);
            try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) {
                    String trackName = rs.getString("trackName"); // ORIGINAL name with formatting
                    String trackNameWS = rs.getString("trackNameWS");
                    String worldName = rs.getString("worldName");

                    World world = Bukkit.getWorld(worldName);
                    if (world == null) {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[getAllTracksWithData] Mundo '" +
                                    worldName +
                                    "' não encontrado para pista: " +
                                    trackName
                            );
                        continue;
                    }

                    Location spawnLocation = new Location(
                        world,
                        rs.getDouble("spawnPoint_x"),
                        rs.getDouble("spawnPoint_y"),
                        rs.getDouble("spawnPoint_z"),
                        rs.getFloat("spawnPoint_yaw"),
                        rs.getFloat("spawnPoint_pitch")
                    );

                    // ✅ Uses ORIGINAL trackName as key (to display in menu)
                    trackDataMap.put(
                        trackName,
                        new TrackData(
                            trackName,
                            spawnLocation,
                            worldName,
                            rs.getString("creatorName"),
                            rs.getString("icon_name") != null
                                ? rs.getString("icon_name")
                                : "N/A",
                            db.getCheckpointCount(
                                trackNameWS.replaceAll("\\s+", "").toLowerCase()
                            ),
                            db.getGameTimeFromResultSet(rs),
                            db.getOpenFromResultSet(rs),
                            rs.getString("minVersion")
                        )
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.plugin
            .getDebugManager()
            .logDatabaseOperation(
                "[getAllTracksWithData] Carregou " +
                    trackDataMap.size() +
                    " pistas"
            );
        return trackDataMap;
    }

    public int getOpenTracksCount() {
        String sql = "SELECT COUNT(*) FROM fr_tracks WHERE open = 1";

        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
            ) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        return 0;
    }

    public void setTrackOpen(String trackName, boolean open) {
        String sql =
            "UPDATE fr_tracks SET open = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setBoolean(1, open);
                ps.setString(2, trackName.replaceAll("\\s+", "").toLowerCase());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public Set<String> getOpenTracks() {
        Set<String> openTracks = new HashSet<>();
        String sql = "SELECT trackName FROM fr_tracks WHERE open = 1";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    openTracks.add(rs.getString("trackName"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return openTracks;
    }

    public List<String> getAllTrackNames() {
        List<String> tracks = new ArrayList<>();
        String sql = "SELECT trackNameWS FROM fr_tracks";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tracks.add(rs.getString("trackNameWS"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return tracks;
    }

    /**
     * Salva os tempos de checkpoint com mecanismo de recuperação em caso de erro de Constraint.
     */

    public boolean isTrackOpen(String trackName) {
        if (trackName == null || trackName.isBlank()) return false;
        String sql =
            "SELECT open FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("open");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }

    public TrackData getTrackData(String trackName) {
        // ✅ Uses LOWER() in the query
        String sql =
            "SELECT trackName, worldName, spawnPoint_x, spawnPoint_y, spawnPoint_z, " +
            "spawnPoint_pitch, spawnPoint_yaw, creatorName, creatorUUID, icon_name, game_time, minVersion " +
            "FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            db.ensureTrackMinVersionColumn(conn);

            // 1. Try to fetch by exact name (display name) first - Resolves conflicts like "Floor is Lava" vs "floorislava"
            String sqlExact =
                "SELECT trackName, worldName, spawnPoint_x, spawnPoint_y, spawnPoint_z, " +
                "spawnPoint_pitch, spawnPoint_yaw, creatorName, creatorUUID, icon_name, trackNameWS, game_time, minVersion " +
                "FROM fr_tracks WHERE LOWER(trackName) = LOWER(?)";

            try (PreparedStatement ps = conn.prepareStatement(sqlExact)) {
                ps.setString(1, trackName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return db.createTrackDataFromResultSet(
                            rs,
                            rs.getString("trackNameWS")
                        );
                    }
                }
            }

            // 2. Fallback: Fetch by trackNameWS (old logic)
            // ✅ Remove only spaces, without toLowerCase to build the search criteria (but the query uses LOWER)
            String trackNameWS = trackName.replaceAll("\\s+", "");
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String trackNameOriginal = rs.getString("trackName"); // Original track name
                        String worldName = rs.getString("worldName");
                        World world = Bukkit.getWorld(worldName);
                        if (world == null) return null;

                        Location spawnLocation = new Location(
                            world,
                            rs.getDouble("spawnPoint_x"),
                            rs.getDouble("spawnPoint_y"),
                            rs.getDouble("spawnPoint_z"),
                            rs.getFloat("spawnPoint_yaw"),
                            rs.getFloat("spawnPoint_pitch")
                        );

                        return new TrackData(
                            trackNameOriginal,
                            spawnLocation,
                            worldName,
                            rs.getString("creatorName"),
                            rs.getString("icon_name"),
                            db.getCheckpointCount(trackNameWS),
                            db.getGameTimeFromResultSet(rs),
                            db.getOpenFromResultSet(rs),
                            rs.getString("minVersion")
                        );
                    }
                }
            } catch (SQLException e) {
                db.handleSqlError(e);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public Location getTrackSpawn(String trackName) {
        if (trackName == null || trackName.isEmpty()) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[getTrackSpawn] trackName é null ou vazio!"
                );
            return null;
        }

        // ✅ Remove only spaces, keep the original case
        String trackNameWS = trackName.replaceAll("\\s+", "");

        // ✅ Uses LOWER() in the query for case-insensitive comparison
        String sql =
            "SELECT spawnPoint_x, spawnPoint_y, spawnPoint_z, spawnPoint_yaw, spawnPoint_pitch, worldName " +
            "FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?) LIMIT 1";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String worldName = rs.getString("worldName");

                        World world = Bukkit.getWorld(worldName);
                        if (world == null) {
                            db.plugin
                                .getDebugManager()
                                .logDatabaseOperation(
                                    "[getTrackSpawn] Mundo '" +
                                        worldName +
                                        "' não encontrado no servidor!"
                                );
                            return null;
                        }

                        Location loc = new Location(
                            world,
                            rs.getDouble("spawnPoint_x"),
                            rs.getDouble("spawnPoint_y"),
                            rs.getDouble("spawnPoint_z"),
                            rs.getFloat("spawnPoint_yaw"),
                            rs.getFloat("spawnPoint_pitch")
                        );

                        return loc;
                    } else {
                        db.plugin
                            .getDebugManager()
                            .logDatabaseOperation(
                                "[getTrackSpawn] Nenhuma pista encontrada com trackNameWS = '" +
                                    trackNameWS +
                                    "'"
                            );
                    }
                }
            } catch (SQLException e) {
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        "[getTrackSpawn] Erro ao buscar spawn: " +
                            e.getMessage()
                    );
                db.handleSqlError(e);
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[getTrackSpawn] Erro na conexão: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    /* =======================================================
          MÉTODOS DE GAME TIME (dia/noite)
======================================================= */

    public long getTrackGameTime(String trackName) {
        if (trackName == null || trackName.isEmpty()) return -1;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql = "SELECT game_time FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        long gameTime = rs.getLong("game_time");
                        if (rs.wasNull()) return -1;
                        return gameTime;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return -1;
    }

    public boolean setTrackGameTime(String trackName, long gameTime) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "").toLowerCase();
        String sql = "UPDATE fr_tracks SET game_time = ? WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setLong(1, gameTime);
                ps.setString(2, trackNameWS);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /* =======================================================
          MÉTODOS DE RESET E EXCLUSÃO DE TEMPOS
======================================================= */

    public boolean saveHologramLocation(
        String trackName,
        Location location
    ) {
        return db.saveHologramLocation(trackName, "java", location);
    }

    public boolean saveHologramLocation(
        String trackName,
        String type,
        Location location
    ) {
        if (trackName == null || location == null) return false;
        if (location.getWorld() == null) return false;

        String trackNameWS = trackName.replaceAll("\\s+", "");
        boolean isBedrock = "bedrock".equalsIgnoreCase(type);

        // Use separate columns for Java and Bedrock locations
        String worldCol = isBedrock ? "bedrock_world" : "world";
        String xCol = isBedrock ? "bedrock_x" : "x";
        String yCol = isBedrock ? "bedrock_y" : "y";
        String zCol = isBedrock ? "bedrock_z" : "z";

        String sqlSelect = "SELECT " + xCol + ", " + yCol + ", " + zCol + ", " + worldCol + " FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            boolean needsUpdate = true;

            try (
                PreparedStatement psSelect = conn.prepareStatement(sqlSelect)
            ) {
                psSelect.setString(1, trackNameWS);
                try (ResultSet rs = psSelect.executeQuery()) {
                    if (rs.next()) {
                        double oldX = rs.getDouble(xCol);
                        double oldY = rs.getDouble(yCol);
                        double oldZ = rs.getDouble(zCol);
                        String oldWorld = rs.getString(worldCol);

                        if (
                            oldX == location.getX() &&
                            oldY == location.getY() &&
                            oldZ == location.getZ() &&
                            location.getWorld().getName().equals(oldWorld)
                        ) {
                            needsUpdate = false;
                        }
                    }
                }
            }

            if (!needsUpdate) return false;

            // Update only the columns for the specific type
            String sqlUpdate = "UPDATE fr_holograms SET " +
                worldCol + " = ?, " +
                xCol + " = ?, " +
                yCol + " = ?, " +
                zCol + " = ? " +
                "WHERE LOWER(trackNameWS) = LOWER(?)";

            try (
                PreparedStatement psUpdate = conn.prepareStatement(sqlUpdate)
            ) {
                psUpdate.setString(1, location.getWorld().getName());
                psUpdate.setDouble(2, location.getX());
                psUpdate.setDouble(3, location.getY());
                psUpdate.setDouble(4, location.getZ());
                psUpdate.setString(5, trackNameWS);

                int rows = psUpdate.executeUpdate();
                if (rows > 0) {
                    db.plugin.getDebugManager().logDatabaseOperation("[FormulaRacing] Leaderboard " + type + " location saved for: " + trackNameWS);
                    return true;
                }

                // Row doesn't exist yet, insert new
                String sqlInsert = isBedrock
                    ? "INSERT INTO fr_holograms (trackNameWS, bedrock_world, bedrock_x, bedrock_y, bedrock_z) VALUES (?, ?, ?, ?, ?)"
                    : "INSERT INTO fr_holograms (trackNameWS, world, x, y, z) VALUES (?, ?, ?, ?, ?)";

                try (
                    PreparedStatement psInsert = conn.prepareStatement(sqlInsert)
                ) {
                    psInsert.setString(1, trackNameWS);
                    psInsert.setString(2, location.getWorld().getName());
                    psInsert.setDouble(3, location.getX());
                    psInsert.setDouble(4, location.getY());
                    psInsert.setDouble(5, location.getZ());

                    return psInsert.executeUpdate() > 0;
                }
            }
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("[FormulaRacing] Erro ao salvar holograma (" + type + "): " + e.getMessage());
            db.handleSqlError(e);
        }
        return false;
    }

    public TrackIconData getTrackIconData(String trackName) {
        String trackNameNoSpaces = trackName.replaceAll("\\s+", "");
        String sql =
            "SELECT icon_name, icon_amount, icon_meta FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameNoSpaces);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String iconName = rs.getString("icon_name");
                        int amount = rs.getInt("icon_amount");
                        if (amount < 1) amount = 1;
                        String meta = rs.getString("icon_meta");
                        return new TrackIconData(iconName != null ? iconName : "PAPER", amount, meta);
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return new TrackIconData("PAPER", 1, null);
    }

    public Location getHologramLocation(String trackName) {
        return db.getHologramLocation(trackName, "java");
    }

    public Location getHologramLocation(String trackName, String type) {
        if (trackName == null) return null;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        boolean isBedrock = "bedrock".equalsIgnoreCase(type);
        String sql = isBedrock
            ? "SELECT bedrock_world AS world, bedrock_x AS x, bedrock_y AS y, bedrock_z AS z FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)"
            : "SELECT world, x, y, z FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String worldName = rs.getString("world");
                        if (worldName == null) return null;
                        World world = Bukkit.getWorld(worldName);
                        if (world == null) return null;
                        return new Location(
                            world,
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z")
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean isHologramEnabled(String trackName, String type) {
        if (trackName == null) return true;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String column = type.equalsIgnoreCase("bedrock") ? "bedrock_enabled" : "java_enabled";
        String sql = "SELECT " + column + " FROM fr_holograms WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(column) == 1;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return true; // default enabled
    }

    public void setHologramEnabled(String trackName, String type, boolean enabled) {
        if (trackName == null) return;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String column = type.equalsIgnoreCase("bedrock") ? "bedrock_enabled" : "java_enabled";
        String sql = "INSERT INTO fr_holograms (trackNameWS, " + column + ") VALUES (?, ?) " +
                     "ON CONFLICT(trackNameWS) DO UPDATE SET " + column + " = excluded." + column;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setInt(2, enabled ? 1 : 0);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    // ── ELO (ranked duels) ────────────────────────────────────────────────────

    public void setTrackFinishAll(String trackNameWS, Location loc) {
        // NOTE: do NOT overwrite fr_tracks.worldName here — that column is the
        // track's own world. Writing the editor's current world over it corrupts
        // the track. The finishAll world is read back from that same column, so
        // finishAll must be set from within the track's own world.
        String sql =
            "UPDATE fr_tracks SET finishAll_x = ?, finishAll_y = ?, finishAll_z = ?, finishAll_yaw = ?, finishAll_pitch = ? WHERE trackNameWS = ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setDouble(1, loc.getX());
            ps.setDouble(2, loc.getY());
            ps.setDouble(3, loc.getZ());
            ps.setDouble(4, loc.getYaw());
            ps.setDouble(5, loc.getPitch());
            ps.setString(6, trackNameWS);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public Location getTrackFinishAll(String trackNameWS) {
        String sql =
            "SELECT finishAll_x, finishAll_y, finishAll_z, finishAll_yaw, finishAll_pitch, worldName FROM fr_tracks WHERE LOWER(trackNameWS) = LOWER(?)";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, trackNameWS);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double x = rs.getDouble("finishAll_x");
                    if (rs.wasNull()) return null;
                    double y = rs.getDouble("finishAll_y");
                    if (rs.wasNull()) return null;
                    double z = rs.getDouble("finishAll_z");
                    if (rs.wasNull()) return null;
                    double yaw = rs.getDouble("finishAll_yaw");
                    if (rs.wasNull()) return null;
                    double pitch = rs.getDouble("finishAll_pitch");
                    if (rs.wasNull()) return null;
                    String worldName = rs.getString("worldName");
                    World world = Bukkit.getWorld(worldName);
                    if (world == null) return null;
                    return new Location(
                        world,
                        x,
                        y,
                        z,
                        (float) yaw,
                        (float) pitch
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public void setTrackFinishPos(
        String trackNameWS,
        int position,
        Location loc
    ) {
        String sql =
            "INSERT OR REPLACE INTO fr_track_finish_positions (trackNameWS, position, x, y, z, yaw, pitch, worldName) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, trackNameWS);
            ps.setInt(2, position);
            ps.setDouble(3, loc.getX());
            ps.setDouble(4, loc.getY());
            ps.setDouble(5, loc.getZ());
            ps.setDouble(6, loc.getYaw());
            ps.setDouble(7, loc.getPitch());
            ps.setString(8, loc.getWorld().getName());
            ps.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public Location getTrackFinishPos(String trackNameWS, int position) {
        // Case-insensitive on trackNameWS: /trackedit stores normalizeTrackName
        // (lowercase, no spaces) but heats may carry the display form. A plain
        // "=" miss silently returned null → no teleport.
        String sql =
            "SELECT x, y, z, yaw, pitch, worldName FROM fr_track_finish_positions WHERE LOWER(trackNameWS) = LOWER(?) AND position = ?";
        try (
            Connection conn = db.getOrConnect();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, trackNameWS);
            ps.setInt(2, position);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double x = rs.getDouble("x");
                    double y = rs.getDouble("y");
                    double z = rs.getDouble("z");
                    double yaw = rs.getDouble("yaw");
                    double pitch = rs.getDouble("pitch");
                    String worldName = rs.getString("worldName");
                    World world = Bukkit.getWorld(worldName);
                    if (world == null) return null;
                    return new Location(
                        world,
                        x,
                        y,
                        z,
                        (float) yaw,
                        (float) pitch
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /* =======================================================
     *                MÉTODOS DE SUPORTE
     * ======================================================= */

    TrackData createTrackDataFromResultSet(
        ResultSet rs,
        String trackNameWSQuery
    ) throws SQLException {
        String trackNameOriginal = rs.getString("trackName");
        String worldName = rs.getString("worldName");
        World world = Bukkit.getWorld(worldName);
        if (world == null) return null;

        Location spawnLocation = new Location(
            world,
            rs.getDouble("spawnPoint_x"),
            rs.getDouble("spawnPoint_y"),
            rs.getDouble("spawnPoint_z"),
            rs.getFloat("spawnPoint_yaw"),
            rs.getFloat("spawnPoint_pitch")
        );

        String effectiveTrackWS = trackNameWSQuery;
        try {
            String ws = rs.getString("trackNameWS");
            if (ws != null) effectiveTrackWS = ws;
        } catch (SQLException ignored) {
            // Column does not exist in result set (original fallback query)
        }

        return new TrackData(
            trackNameOriginal,
            spawnLocation,
            worldName,
            rs.getString("creatorName"),
            rs.getString("icon_name"),
            db.getCheckpointCount(effectiveTrackWS),
            db.getGameTimeFromResultSet(rs),
            db.getOpenFromResultSet(rs),
            rs.getString("minVersion")
        );
    }

    boolean getOpenFromResultSet(ResultSet rs) {
        try {
            return rs.getBoolean("open");
        } catch (SQLException e) {
            return true;
        }
    }

    Long getGameTimeFromResultSet(ResultSet rs) throws SQLException {
        try {
            return rs.getObject("game_time", Long.class);
        } catch (SQLException e) {
            return null;
        }
    }

    // --- ASYNC WRAPPERS ---

    public int getTrackMinObuVersion(String trackNameWS) {
        String trackNameNormalized = trackNameWS.replaceAll("\\s+", "");
        String sql = "SELECT minObuVersion FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameNormalized);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt("minObuVersion");
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return 1;
    }

    public boolean checkPlayerObuVersion(UUID playerUUID, String trackNameWS) {
        int playerVersion = FormulaRacing.getInstance().getOpenBoatUtilsVersion(playerUUID);
        int minVersion = db.getTrackMinObuVersion(trackNameWS);
        return playerVersion >= minVersion;
    }

    public boolean checkPlayerMcVersion(Player player, String trackNameWS) {
        return db.checkMcVersion(player.getProtocolVersion(), trackNameWS);
    }

    // ===================== Teams =====================

    public boolean checkMcVersion(int currentProtocol, String trackNameWS) {
        return MinecraftVersion.meetsMinimum(currentProtocol, db.getTrackMinVersion(trackNameWS));
    }
}
