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

final class GridCameraRepository {
    private final DatabaseManager db;

    GridCameraRepository(DatabaseManager db) {
        this.db = db;
    }

    public boolean addGridPosition(
        String trackName,
        int gridId,
        Location location
    ) {
        String sql =
            "INSERT INTO fr_grid_positions (id, trackNameWS, positionIndex, x, y, z, yaw, pitch, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(trackNameWS, positionIndex) DO UPDATE SET " +
            "x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch, world = excluded.world";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, gridId);
                ps.setString(2, trackName.replaceAll("\\s+", "").toLowerCase());
                ps.setInt(3, gridId);
                ps.setDouble(4, location.getX());
                ps.setDouble(5, location.getY());
                ps.setDouble(6, location.getZ());
                ps.setDouble(7, location.getYaw());
                ps.setDouble(8, location.getPitch());
                ps.setString(9, location.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean removeGridPosition(
        String trackName,
        int gridNumber
    ) {
        String sql =
            "DELETE FROM fr_grid_positions WHERE LOWER(trackNameWS) = LOWER(?) AND positionIndex = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.setInt(2, gridNumber);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public List<GridPosition> getGridPositions(String trackName) {
        List<GridPosition> positions = new ArrayList<>();
        String sql =
            "SELECT positionIndex, x, y, z, yaw, pitch, world FROM fr_grid_positions WHERE LOWER(trackNameWS) = LOWER(?) ORDER BY positionIndex ASC";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String worldName = rs.getString("world");
                        World world = Bukkit.getWorld(worldName);
                        if (world == null) continue;

                        positions.add(
                            new GridPosition(
                                rs.getInt("positionIndex"),
                                rs.getDouble("x"),
                                rs.getDouble("y"),
                                rs.getDouble("z"),
                                rs.getDouble("yaw"),
                                rs.getDouble("pitch"),
                                worldName
                            )
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return positions;
    }

    public boolean clearGridPositions(String trackName) {
        String sql =
            "DELETE FROM fr_grid_positions WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.executeUpdate();
                return true;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean addQualiGridPosition(
        String trackName,
        int id,
        Location location
    ) {
        String sql =
            "INSERT INTO fr_qualigrid_positions (id, trackNameWS, positionIndex, x, y, z, yaw, pitch, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(trackNameWS, positionIndex) DO UPDATE SET " +
            "x = excluded.x, y = excluded.y, z = excluded.z, yaw = excluded.yaw, pitch = excluded.pitch, world = excluded.world";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                ps.setString(2, trackName.replaceAll("\\s+", "").toLowerCase());
                ps.setInt(3, id);
                ps.setDouble(4, location.getX());
                ps.setDouble(5, location.getY());
                ps.setDouble(6, location.getZ());
                ps.setDouble(7, location.getYaw());
                ps.setDouble(8, location.getPitch());
                ps.setString(9, location.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public boolean removeQualiGridPosition(
        String trackName,
        int id
    ) {
        String sql =
            "DELETE FROM fr_qualigrid_positions WHERE LOWER(trackNameWS) = LOWER(?) AND positionIndex = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.setInt(2, id);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public List<GridPosition> getQualiGridPositions(String trackName) {
        List<GridPosition> positions = new ArrayList<>();
        String sql =
            "SELECT positionIndex, x, y, z, yaw, pitch, world FROM fr_qualigrid_positions WHERE LOWER(trackNameWS) = LOWER(?) ORDER BY positionIndex ASC";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String worldName = rs.getString("world");
                        World world = Bukkit.getWorld(worldName);
                        if (world == null) continue;

                        positions.add(
                            new GridPosition(
                                rs.getInt("positionIndex"),
                                rs.getDouble("x"),
                                rs.getDouble("y"),
                                rs.getDouble("z"),
                                rs.getDouble("yaw"),
                                rs.getDouble("pitch"),
                                worldName
                            )
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return positions;
    }

    public boolean clearQualiGridPositions(String trackName) {
        String sql =
            "DELETE FROM fr_qualigrid_positions WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.executeUpdate();
                return true;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public List<Integer> getCamerasForTrack(String trackName) {
        List<Integer> cameraIds = new ArrayList<>();
        String sql =
            "SELECT id FROM fr_cameras WHERE LOWER(trackNameWS) = LOWER(?) ORDER BY id ASC";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) cameraIds.add(rs.getInt("id"));
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return cameraIds;
    }

    public List<Location> getAllCameras() {
        List<Location> cameras = new ArrayList<>();
        String sql = "SELECT x, y, z, yaw, pitch FROM fr_cameras";
        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) {
                    cameras.add(
                        new Location(
                            Bukkit.getWorld("world"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch")
                        )
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return cameras;
    }

    /* =======================================================
           MÉTODOS DE GRID, DONO, STATUS E DUELOS
======================================================= */

    public Location getGridLocation(String trackName, int gridId) {
        String sql =
            "SELECT x, y, z, yaw, pitch, world FROM fr_grid_positions WHERE LOWER(trackNameWS) = LOWER(?) AND positionIndex = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackName.replaceAll("\\s+", ""));
                ps.setInt(2, gridId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String worldName = rs.getString("world");
                        World world = Bukkit.getWorld(worldName);
                        if (world == null) return null;

                        return new Location(
                            world,
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch")
                        );
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public void addCamera(int id, String trackName, Location loc) {
        String sql =
            "INSERT INTO fr_cameras(id, trackNameWS, x, y, z, yaw, pitch) " +
            "VALUES(?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(id) DO UPDATE SET " +
            "trackNameWS = excluded.trackNameWS, x = excluded.x, y = excluded.y, z = excluded.z, " +
            "yaw = excluded.yaw, pitch = excluded.pitch";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                ps.setString(2, trackName);
                ps.setDouble(3, loc.getX());
                ps.setDouble(4, loc.getY());
                ps.setDouble(5, loc.getZ());
                ps.setFloat(6, loc.getYaw());
                ps.setFloat(7, loc.getPitch());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
    }

    public boolean removeCamera(String trackName, int cameraId) {
        if (trackName == null || trackName.isBlank()) return false;
        String sql = "DELETE FROM fr_cameras WHERE id = ? AND trackNameWS = ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, cameraId);
                ps.setString(2, trackName.replaceAll("\\s+", "").toLowerCase());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    public List<Location> getCameras(String trackName) {
        List<Location> cameras = new ArrayList<>();
        if (trackName == null || trackName.isBlank()) return cameras;

        // ✅ Remove only spaces, without toLowerCase
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "SELECT x, y, z FROM fr_cameras WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        double x = rs.getDouble("x");
                        double y = rs.getDouble("y");
                        double z = rs.getDouble("z");
                        // Try to get the default world safely
                        World defaultWorld = db.plugin
                            .getServer()
                            .getWorlds()
                            .get(0);
                        cameras.add(new Location(defaultWorld, x, y, z));
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao listar câmeras: " + e.getMessage()
                );
            db.handleSqlError(e);
        }
        return cameras;
    }
}
