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

final class CheckpointRepository {
    private final DatabaseManager db;

    CheckpointRepository(DatabaseManager db) {
        this.db = db;
    }

    public List<Integer> getCheckpointIds(String trackNameWS) {
        List<Integer> ids = new ArrayList<>();
        String sql =
            "SELECT checkpointId FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?) ORDER BY checkpointId ASC";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, trackNameWS);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) ids.add(rs.getInt("checkpointId"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return ids;
    }

    public List<RegionData> getCheckpoints(String trackNameWS) {
        if (trackNameWS == null) return new ArrayList<>();
        String cleanTrack = trackNameWS.toLowerCase();

        if (db.checkpointsCache.containsKey(cleanTrack)) {
            return new ArrayList<>(db.checkpointsCache.get(cleanTrack));
        }

        List<RegionData> checkpoints = new ArrayList<>();
        String sql =
            "SELECT checkpointId, worldName, shape, points, min_x, min_y, min_z, max_x, max_y, max_z " +
            "FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?) ORDER BY checkpointId ASC";

        String trackNameDisplay = trackNameWS;
        TrackData td = db.getTrackData(trackNameWS);
        if (td != null) {
            trackNameDisplay = td.getTrackName();
        }

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, cleanTrack);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String worldName = rs.getString("worldName");
                        if (Bukkit.getWorld(worldName) == null) continue;

                        String shape = rs.getString("shape");
                        if (shape == null) shape = "AABB";
                        String points = rs.getString("points");

                        checkpoints.add(
                            new RegionData(
                                rs.getInt("checkpointId"),
                                trackNameDisplay,
                                trackNameWS,
                                "CHECKPOINT",
                                shape,
                                points,
                                rs.getDouble("min_x"),
                                rs.getDouble("min_y"),
                                rs.getDouble("min_z"),
                                rs.getDouble("max_x"),
                                rs.getDouble("max_y"),
                                rs.getDouble("max_z"),
                                worldName
                            )
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }

        db.checkpointsCache.put(cleanTrack, new ArrayList<>(checkpoints));
        return checkpoints;
    }

    public void clearCheckpointsCache(String trackNameWS) {
        if (trackNameWS == null) {
            db.checkpointsCache.clear();
            db.checkpointCountCache.clear();
        } else {
            String cleanTrack = trackNameWS.toLowerCase();
            db.checkpointsCache.remove(cleanTrack);
            db.checkpointCountCache.remove(cleanTrack);
        }
    }

    public int getCheckpointCount(String trackNameWS) {
        if (trackNameWS == null) return 0;
        String normalized = trackNameWS.toLowerCase();

        if (db.checkpointCountCache.containsKey(normalized)) {
            return db.checkpointCountCache.get(normalized);
        }

        synchronized (db) {
            // Double check
            if (db.checkpointCountCache.containsKey(normalized)) {
                return db.checkpointCountCache.get(normalized);
            }

            String sql =
                "SELECT COUNT(*) AS total FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?)";
            try {
                Connection conn = db.getOrConnect();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, trackNameWS);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            int count = rs.getInt("total");
                            db.checkpointCountCache.put(normalized, count);
                            return count;
                        }
                    }
                }
            } catch (SQLException e) {
                db.handleSqlError(e);
            }
        }
        return 0;
    }

    public void clearCheckpointCountCache(String trackNameWS) {
        if (trackNameWS == null) {
            db.checkpointCountCache.clear();
        } else {
            db.checkpointCountCache.remove(trackNameWS.toLowerCase());
        }
    }

    /**
     * Remove os caches por jogador (idioma, cores e preferências de scoreboard).
     * Chamado no quit para evitar que o mapa cresça indefinidamente conforme
     * jogadores únicos entram e saem do servidor.
     */

    public boolean addCheckpoint(
        int checkpointId,
        String trackNameWS,
        Player player
    ) {
        if (!WorldEditSelect.hasSelection(player)) return false;

        // Polygonal WorldEdit selection -> POLY checkpoint (points in XZ).
        WorldEditSelect.SelectionData sel = WorldEditSelect.getSelectionData(player);
        if (sel != null && "POLY".equals(sel.getShape()) && sel.getPoints() != null && sel.getPoints().size() >= 3) {
            String polyPoints = WorldEditSelect.getPointsString(sel.getPoints());
            return db.addCheckpointPoly(checkpointId, trackNameWS, player, polyPoints);
        }

        Location selMin = WorldEditSelect.getMin(player);
        Location selMax = WorldEditSelect.getMax(player);
        String world = selMin.getWorld().getName();

        double minX = Math.min(selMin.getX(), selMax.getX()),
            minY = Math.min(selMin.getY(), selMax.getY()),
            minZ = Math.min(selMin.getZ(), selMax.getZ());
        double maxX = Math.max(selMin.getX(), selMax.getX()),
            maxY = Math.max(selMin.getY(), selMax.getY()),
            maxZ = Math.max(selMin.getZ(), selMax.getZ());

        try {
            Connection conn = db.getOrConnect();
            conn.setAutoCommit(false); // Atomic: prevents skipped or duplicate IDs

            try {
                int finalId = checkpointId;
                if (finalId <= 0) {
                    try (
                        PreparedStatement ps = conn.prepareStatement(
                            "SELECT MAX(checkpointId) FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?)"
                        )
                    ) {
                        ps.setString(1, trackNameWS);
                        try (ResultSet rs = ps.executeQuery()) {
                            finalId = rs.next() ? rs.getInt(1) + 1 : 1;
                        }
                    }
                }

                String sqlInsert =
                    "INSERT INTO fr_checkpoint (checkpointId, trackNameWS, worldName, min_x, min_y, min_z, max_x, max_y, max_z) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sqlInsert)) {
                    ps.setInt(1, finalId);
                    ps.setString(2, trackNameWS);
                    ps.setString(3, world);
                    ps.setDouble(4, minX);
                    ps.setDouble(5, minY);
                    ps.setDouble(6, minZ);
                    ps.setDouble(7, maxX);
                    ps.setDouble(8, maxY);
                    ps.setDouble(9, maxZ);
                    ps.executeUpdate();
                }

                conn.commit();
                db.clearCheckpointsCache(trackNameWS);
                db.clearCheckpointTimesForTrack(trackNameWS);
                return true;
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean addCheckpointPoly(
        int checkpointId,
        String trackNameWS,
        Player player,
        String points
    ) {
        if (!WorldEditSelect.hasSelection(player)) return false;

        Location selMin = WorldEditSelect.getMin(player);
        Location selMax = WorldEditSelect.getMax(player);
        String world = selMin.getWorld().getName();

        double minX = Math.min(selMin.getX(), selMax.getX());
        double minY = Math.min(selMin.getY(), selMax.getY());
        double minZ = Math.min(selMin.getZ(), selMax.getZ());
        double maxX = Math.max(selMin.getX(), selMax.getX());
        double maxY = Math.max(selMin.getY(), selMax.getY());
        double maxZ = Math.max(selMin.getZ(), selMax.getZ());

        try {
            Connection conn = db.getOrConnect();
            conn.setAutoCommit(false);

            try {
                int finalId = checkpointId;
                if (finalId <= 0) {
                    try (
                        PreparedStatement ps = conn.prepareStatement(
                            "SELECT MAX(checkpointId) FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?)"
                        )
                    ) {
                        ps.setString(1, trackNameWS);
                        try (ResultSet rs = ps.executeQuery()) {
                            finalId = rs.next() ? rs.getInt(1) + 1 : 1;
                        }
                    }
                }

                String sqlInsert =
                    "INSERT INTO fr_checkpoint (checkpointId, trackNameWS, worldName, shape, points, min_x, min_y, min_z, max_x, max_y, max_z) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sqlInsert)) {
                    ps.setInt(1, finalId);
                    ps.setString(2, trackNameWS);
                    ps.setString(3, world);
                    ps.setString(4, "POLY");
                    ps.setString(5, points);
                    ps.setDouble(6, minX);
                    ps.setDouble(7, minY);
                    ps.setDouble(8, minZ);
                    ps.setDouble(9, maxX);
                    ps.setDouble(10, maxY);
                    ps.setDouble(11, maxZ);
                    ps.executeUpdate();
                }

                conn.commit();
                db.clearCheckpointsCache(trackNameWS);
                db.clearCheckpointTimesForTrack(trackNameWS);
                return true;
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /* =======================================================
          MÉTODOS DE REGIÕES, CHECKPOINTS E CRIAÇÃO
     ======================================================= */

    public List<RegionData> getAllRegions() {
        List<RegionData> list = new ArrayList<>();
        String sql =
            "SELECT r.id, r.trackNameWS, r.regionType, r.regionShape, r.worldName, " +
            "r.min_x, r.min_y, r.min_z, r.max_x, r.max_y, r.max_z, r.points, " +
            "COALESCE(t.trackName, r.trackNameWS) as displayName " +
            "FROM fr_regions r " +
            "LEFT JOIN fr_tracks t ON LOWER(r.trackNameWS) = LOWER(t.trackNameWS)";
        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) {
                    list.add(
                        new RegionData(
                            rs.getInt("id"),
                            rs.getString("displayName"),
                            rs.getString("trackNameWS"),
                            rs.getString("regionType"),
                            rs.getString("regionShape"),
                            rs.getString("points"),
                            rs.getDouble("min_x"),
                            rs.getDouble("min_y"),
                            rs.getDouble("min_z"),
                            rs.getDouble("max_x"),
                            rs.getDouble("max_y"),
                            rs.getDouble("max_z"),
                            rs.getString("worldName")
                        )
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return list;
    }

    public List<double[]> getItemBoxes(String trackName) {
        List<double[]> boxes = new ArrayList<>();
        String trackWS = trackName.replaceAll("\\s+", "");
        String sql = """
            SELECT id, min_x, min_y, min_z, max_x, max_y, max_z
            FROM fr_regions
            WHERE LOWER(trackNameWS) = LOWER(?) AND regionType = 'ITEMBOX'
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        double x = (rs.getDouble("min_x") + rs.getDouble("max_x")) / 2.0;
                        double y = (rs.getDouble("min_y") + rs.getDouble("max_y")) / 2.0;
                        double z = (rs.getDouble("min_z") + rs.getDouble("max_z")) / 2.0;
                        double radius = Math.max(
                            Math.abs(rs.getDouble("max_x") - rs.getDouble("min_x")),
                            Math.abs(rs.getDouble("max_z") - rs.getDouble("min_z"))
                        ) / 2.0;
                        boxes.add(new double[]{x, y, z, radius, rs.getInt("id")});
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return boxes;
    }

    /**
     * Verifica se uma pista é um CIRCUITO FECHADO.
     * Retorna FALSE se for POINT-TO-POINT (Sprint, Parkour, etc), ou seja,
     * se START e END forem regiões distintas em locais diferentes.
     */

    public boolean isCircuit(String trackNameWS) {
        if (trackNameWS == null || trackNameWS.isEmpty()) return true;

        List<RegionData> trackRegions = db.getAllRegions()
            .stream()
            .filter(r -> r.getTrackNameWS().equalsIgnoreCase(trackNameWS))
            .toList();

        RegionData start = null;
        RegionData end = null;

        for (RegionData r : trackRegions) {
            if ("START".equalsIgnoreCase(r.getType())) {
                start = r;
            } else if ("END".equalsIgnoreCase(r.getType())) {
                end = r;
            }
        }

        // If there's no END, we assume it's a circuit (or incomplete, but we treat it as circuit for safety)
        if (end == null) return true;
        // If there's no START, same thing
        if (start == null) return true;

        // If START and END are the SAME region (same ID or technically overlapping), it's a circuit
        // But the convention is: if a separate END exists that is not the START, it's sprint.
        // In Heats.java, generally if the region is type START it counts as a lap.
        // If it's Sprint, the lap only closes at END.

        // Let's compare the distance between the centers
        double startX = (start.getMinX() + start.getMaxX()) / 2.0;
        double startZ = (start.getMinZ() + start.getMaxZ()) / 2.0;
        double endX = (end.getMinX() + end.getMaxX()) / 2.0;
        double endZ = (end.getMinZ() + end.getMaxZ()) / 2.0;

        double distSq = Math.pow(startX - endX, 2) + Math.pow(startZ - endZ, 2);

        // If the distance is significant (> 20 blocks), we consider Point-to-Point
        // 400 = 20^2
        return distSq < 400;
    }

    public boolean deleteRegionById(int regionId) {
        String trackOfRegion = db.getTrackNameWSForRegion(regionId);
        String sql = "DELETE FROM fr_regions WHERE id = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, regionId);
                boolean deleted = stmt.executeUpdate() > 0;
                if (deleted && trackOfRegion != null) {
                    db.clearCheckpointTimesForTrack(trackOfRegion);
                }
                return deleted;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /** Resolves the track that owns a region so geometry changes can drop stale deltas. */

    String getTrackNameWSForRegion(int regionId) {
        try (Connection conn = db.getOrConnect();
             PreparedStatement ps = conn.prepareStatement(
                 "SELECT trackNameWS FROM fr_regions WHERE id = ?"
             )) {
            ps.setInt(1, regionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("trackNameWS");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    /** Resolves the track that owns a checkpoint so geometry changes can drop stale deltas. */

    String getTrackNameWSForCheckpoint(int checkpointRowId) {
        try (Connection conn = db.getOrConnect();
             PreparedStatement ps = conn.prepareStatement(
                 "SELECT trackNameWS FROM fr_checkpoint WHERE id = ?"
             )) {
            ps.setInt(1, checkpointRowId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("trackNameWS");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean removeCheckpoint(
        String trackName,
        int checkpointId
    ) {
        String sql =
            "DELETE FROM fr_checkpoint WHERE LOWER(trackNameWS) = LOWER(?) AND checkpointId = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, trackName.replaceAll("\\s+", ""));
                stmt.setInt(2, checkpointId);
                boolean deleted = stmt.executeUpdate() > 0;
                if (deleted) {
                    db.clearCheckpointTimesForTrack(trackName);
                    db.clearCheckpointsCache(trackName.replaceAll("\\s+", ""));
                }
                return deleted;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean removeCheckpointById(int id) {
        String trackOfCheckpoint = db.getTrackNameWSForCheckpoint(id);
        String sql = "DELETE FROM fr_checkpoint WHERE id = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, id);
                boolean deleted = stmt.executeUpdate() > 0;
                if (deleted && trackOfCheckpoint != null) {
                    db.clearCheckpointTimesForTrack(trackOfCheckpoint);
                    db.clearCheckpointsCache(trackOfCheckpoint);
                }
                return deleted;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean updateRegionBounds(
        int regionId,
        double minX,
        double minY,
        double minZ,
        double maxX,
        double maxY,
        double maxZ
    ) {
        String trackOfRegion = db.getTrackNameWSForRegion(regionId);
        String sql =
            "UPDATE fr_regions SET min_x=?, min_y=?, min_z=?, max_x=?, max_y=?, max_z=? WHERE id=?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setDouble(1, minX);
                stmt.setDouble(2, minY);
                stmt.setDouble(3, minZ);
                stmt.setDouble(4, maxX);
                stmt.setDouble(5, maxY);
                stmt.setDouble(6, maxZ);
                stmt.setInt(7, regionId);
                boolean updated = stmt.executeUpdate() > 0;
                if (updated && trackOfRegion != null) {
                    db.clearCheckpointTimesForTrack(trackOfRegion);
                }
                return updated;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public int saveRegion(
        String track,
        Location min,
        Location max,
        String type
    ) {
        return db.saveRegion(track, min, max, type, "AABB", null);
    }

    public int saveRegion(
        String track,
        Location min,
        Location max,
        String type,
        String shape,
        List<Location> points
    ) {
        if (
            track == null || min == null || max == null || type == null
        ) return -1;
        String trackWS = track.replace(" ", "").toLowerCase();
        String normalizedType = type.toUpperCase();
        String regionShape = shape != null ? shape.toUpperCase() : "AABB";
        String pointsStr = WorldEditSelect.getPointsString(points);

        double minX = Math.min(min.getX(), max.getX()),
            minY = Math.min(min.getY(), max.getY()),
            minZ = Math.min(min.getZ(), max.getZ());
        double maxX = Math.max(min.getX(), max.getX()),
            maxY = Math.max(min.getY(), max.getY()),
            maxZ = Math.max(min.getZ(), max.getZ());

        try {
            Connection conn = db.getOrConnect();
            // Remove previous of the same type (except RESET, which can have multiple)
            int deletedCount = 0;
            if (!normalizedType.equals("RESET")) {
                try (
                    PreparedStatement psDel = conn.prepareStatement(
                        "DELETE FROM fr_regions WHERE trackNameWS=? AND regionType=?"
                    )
                ) {
                    psDel.setString(1, trackWS);
                    psDel.setString(2, normalizedType);
                    deletedCount = psDel.executeUpdate();
                }
            }

            if (deletedCount > 0) {
                db.plugin
                    .getDebugManager()
                    .logDatabaseOperation(
                        String.format(
                            "§e[REGION] Deletadas %d região(ões) %s anterior(es) da pista '%s' (normalizado: '%s')",
                            deletedCount,
                            normalizedType,
                            track,
                            trackWS
                        )
                    );
            }

            String insertSql =
                "INSERT INTO fr_regions (trackNameWS, regionType, regionShape, worldName, min_x, min_y, min_z, max_x, max_y, max_z, points) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (
                PreparedStatement psIns = conn.prepareStatement(
                    insertSql,
                    Statement.RETURN_GENERATED_KEYS
                )
            ) {
                psIns.setString(1, trackWS);
                psIns.setString(2, normalizedType);
                psIns.setString(3, regionShape);
                psIns.setString(4, min.getWorld().getName());
                psIns.setDouble(5, minX);
                psIns.setDouble(6, minY);
                psIns.setDouble(7, minZ);
                psIns.setDouble(8, maxX);
                psIns.setDouble(9, maxY);
                psIns.setDouble(10, maxZ);
                psIns.setString(11, pointsStr);
                psIns.executeUpdate();
                try (ResultSet keys = psIns.getGeneratedKeys()) {
                    if (keys.next()) {
                        db.clearCheckpointTimesForTrack(trackWS);
                        return keys.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return -1;
    }

    public void cleanOrphanedCheckpoints() {
        String sql =
            "DELETE FROM fr_checkpoint_times WHERE timetrial_id NOT IN (SELECT id FROM fr_player_times)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int deleted = ps.executeUpdate();

                if (deleted > 0) {
                    db.plugin
                        .getDebugManager()
                        .logDatabaseOperation(
                            "[FormulaRacing] 🧹 Limpeza de checkpoints órfãos: " +
                                deleted +
                                " registros removidos."
                        );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "⚠️ Erro ao limpar checkpoints órfãos: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
    }
}
