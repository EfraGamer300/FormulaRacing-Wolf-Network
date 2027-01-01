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

final class PitStopRepository {
    private final DatabaseManager db;

    PitStopRepository(DatabaseManager db) {
        this.db = db;
    }

    public boolean savePitStopStart(
        String trackName,
        Location min,
        Location max
    ) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "INSERT INTO fr_pit_stops (trackNameWS, " +
            "minX, minY, minZ, maxX, maxY, maxZ, " +
            "startMinX, startMinY, startMinZ, startMaxX, startMaxY, startMaxZ, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET " +
            "startMinX=excluded.startMinX, startMinY=excluded.startMinY, startMinZ=excluded.startMinZ, " +
            "startMaxX=excluded.startMaxX, startMaxY=excluded.startMaxY, startMaxZ=excluded.startMaxZ, " +
            "minX=excluded.minX, minY=excluded.minY, minZ=excluded.minZ, " +
            "maxX=excluded.maxX, maxY=excluded.maxY, maxZ=excluded.maxZ";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, min.getX());
                ps.setDouble(3, min.getY());
                ps.setDouble(4, min.getZ());
                ps.setDouble(5, max.getX());
                ps.setDouble(6, max.getY());
                ps.setDouble(7, max.getZ());
                ps.setDouble(8, min.getX());
                ps.setDouble(9, min.getY());
                ps.setDouble(10, min.getZ());
                ps.setDouble(11, max.getX());
                ps.setDouble(12, max.getY());
                ps.setDouble(13, max.getZ());
                ps.setString(14, min.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Inicializa todas as tabelas do banco de dados.
     * @param conn A conexão ativa passada pelo método inicializador para evitar recursão.
     */

    public boolean savePitStopEntry(
        String trackName,
        Location min,
        Location max
    ) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        // Includes legacy columns minX..maxZ (NOT NULL) for compatibility
        String sql =
            "INSERT INTO fr_pit_stops (trackNameWS, " +
            "minX, minY, minZ, maxX, maxY, maxZ, " +
            "entryMinX, entryMinY, entryMinZ, entryMaxX, entryMaxY, entryMaxZ, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET " +
            "entryMinX=excluded.entryMinX, entryMinY=excluded.entryMinY, entryMinZ=excluded.entryMinZ, " +
            "entryMaxX=excluded.entryMaxX, entryMaxY=excluded.entryMaxY, entryMaxZ=excluded.entryMaxZ, " +
            "minX=excluded.minX, minY=excluded.minY, minZ=excluded.minZ, " +
            "maxX=excluded.maxX, maxY=excluded.maxY, maxZ=excluded.maxZ";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                // legacy minX..maxZ = entry values (ensures NOT NULL)
                ps.setDouble(2, min.getX());
                ps.setDouble(3, min.getY());
                ps.setDouble(4, min.getZ());
                ps.setDouble(5, max.getX());
                ps.setDouble(6, max.getY());
                ps.setDouble(7, max.getZ());

                // entryMin/Max
                ps.setDouble(8, min.getX());
                ps.setDouble(9, min.getY());
                ps.setDouble(10, min.getZ());
                ps.setDouble(11, max.getX());
                ps.setDouble(12, max.getY());
                ps.setDouble(13, max.getZ());
                ps.setString(14, min.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Salva pit stop exit region para uma pista
     */

    public boolean savePitStopExit(
        String trackName,
        Location min,
        Location max
    ) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "INSERT INTO fr_pit_stops (trackNameWS, " +
            "minX, minY, minZ, maxX, maxY, maxZ, " +
            "exitMinX, exitMinY, exitMinZ, exitMaxX, exitMaxY, exitMaxZ, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET " +
            "exitMinX=excluded.exitMinX, exitMinY=excluded.exitMinY, exitMinZ=excluded.exitMinZ, " +
            "exitMaxX=excluded.exitMaxX, exitMaxY=excluded.exitMaxY, exitMaxZ=excluded.exitMaxZ";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, min.getX());
                ps.setDouble(3, min.getY());
                ps.setDouble(4, min.getZ());
                ps.setDouble(5, max.getX());
                ps.setDouble(6, max.getY());
                ps.setDouble(7, max.getZ());
                ps.setDouble(8, min.getX());
                ps.setDouble(9, min.getY());
                ps.setDouble(10, min.getZ());
                ps.setDouble(11, max.getX());
                ps.setDouble(12, max.getY());
                ps.setDouble(13, max.getZ());
                ps.setString(14, min.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Salva pit stop AREA de minigame
     */

    public boolean savePitStopArea(
        String trackName,
        Location min,
        Location max
    ) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "INSERT INTO fr_pit_stops (trackNameWS, " +
            "minX, minY, minZ, maxX, maxY, maxZ, " +
            "areaMinX, areaMinY, areaMinZ, areaMaxX, areaMaxY, areaMaxZ, world) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET " +
            "areaMinX=excluded.areaMinX, areaMinY=excluded.areaMinY, areaMinZ=excluded.areaMinZ, " +
            "areaMaxX=excluded.areaMaxX, areaMaxY=excluded.areaMaxY, areaMaxZ=excluded.areaMaxZ";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, min.getX());
                ps.setDouble(3, min.getY());
                ps.setDouble(4, min.getZ());
                ps.setDouble(5, max.getX());
                ps.setDouble(6, max.getY());
                ps.setDouble(7, max.getZ());
                ps.setDouble(8, min.getX());
                ps.setDouble(9, min.getY());
                ps.setDouble(10, min.getZ());
                ps.setDouble(11, max.getX());
                ps.setDouble(12, max.getY());
                ps.setDouble(13, max.getZ());
                ps.setString(14, min.getWorld().getName());
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }


    /**
     * Remove pit stop region de uma pista
     */

    public boolean removePitStop(String trackName) {
        if (trackName == null) return false;
        String trackNameWS = trackName.replaceAll("\\s+", "");
        String sql =
            "DELETE FROM fr_pit_stops WHERE LOWER(trackNameWS) = LOWER(?)";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                return ps.executeUpdate() > 0;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            return false;
        }
    }

    /**
     * Retorna todos os pit stops de todas as pistas, incluindo a região de Start
     */

    public List<PitStopData> getAllPitStops() {
        List<PitStopData> pitStops = new ArrayList<>();
        String sql =
            "SELECT trackNameWS, world, " +
            "entryMinX, entryMinY, entryMinZ, entryMaxX, entryMaxY, entryMaxZ, " +
            "exitMinX, exitMinY, exitMinZ, exitMaxX, exitMaxY, exitMaxZ, " +
            "areaMinX, areaMinY, areaMinZ, areaMaxX, areaMaxY, areaMaxZ, " +
            "startMinX, startMinY, startMinZ, startMaxX, startMaxY, startMaxZ " +
            "FROM fr_pit_stops";
        try {
            Connection conn = db.getOrConnect();
            try (
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()
            ) {
                while (rs.next()) {
                    String worldName = rs.getString("world");
                    World world = Bukkit.getWorld(worldName);
                    if (world == null) continue;

                    // Fetching each Location individually (Min and Max of each region)
                    Location entryMin = db.createLocation(world, rs, "entryMin");
                    Location entryMax = db.createLocation(world, rs, "entryMax");

                    Location exitMin = db.createLocation(world, rs, "exitMin");
                    Location exitMax = db.createLocation(world, rs, "exitMax");

                    Location areaMin = db.createLocation(world, rs, "areaMin");
                    Location areaMax = db.createLocation(world, rs, "areaMax");

                    Location startMin = db.createLocation(world, rs, "startMin");
                    Location startMax = db.createLocation(world, rs, "startMax");

                    // Now we pass the 9 arguments in the correct order
                    pitStops.add(
                        db.new PitStopData(
                            rs.getString("trackNameWS"),
                            entryMin,
                            entryMax,
                            exitMin,
                            exitMax,
                            areaMin,
                            areaMax,
                            startMin,
                            startMax
                        )
                    );
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return pitStops;
    }

    /**
     * Método auxiliar que agora recebe exatamente 3 argumentos.
     */

    Location createLocation(World world, ResultSet rs, String prefix)
        throws SQLException {
        if (rs.getObject(prefix + "X") == null) return null;
        return new Location(
            world,
            rs.getDouble(prefix + "X"),
            rs.getDouble(prefix + "Y"),
            rs.getDouble(prefix + "Z")
        );
    }

    // Helper to create TrackData from ResultSet (prevents code duplication)
}
