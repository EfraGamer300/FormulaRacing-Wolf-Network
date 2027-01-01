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

final class DrsRepository {
    private final DatabaseManager db;

    DrsRepository(DatabaseManager db) {
        this.db = db;
    }

    public boolean saveDrsZone(
            String trackName,
            String type, // "detect", "drs", "end"
            Location min,
            Location max
    ) {
        // Validate inputs
        if (trackName == null || trackName.isBlank()) {
            Bukkit.getLogger().warning("[FormulaRacing] saveDrsZone: trackName is null or blank");
            return false;
        }
        if (type == null || type.isBlank()) {
            Bukkit.getLogger().warning("[FormulaRacing] saveDrsZone: type is null or blank");
            return false;
        }
        if (min == null || max == null) {
            Bukkit.getLogger().warning("[FormulaRacing] saveDrsZone: min or max location is null");
            return false;
        }
        if (min.getWorld() == null) {
            Bukkit.getLogger().warning("[FormulaRacing] saveDrsZone: min location has no world");
            return false;
        }

        // Normalize coordinates (ensure min is actually the minimum)
        double minX = Math.min(min.getX(), max.getX());
        double minY = Math.min(min.getY(), max.getY());
        double minZ = Math.min(min.getZ(), max.getZ());
        double maxX = Math.max(min.getX(), max.getX());
        double maxY = Math.max(min.getY(), max.getY());
        double maxZ = Math.max(min.getZ(), max.getZ());

        String sql = "INSERT INTO fr_drs (trackNameWS, world, type, " +
                "regionMinX, regionMinY, regionMinZ, " +
                "regionMaxX, regionMaxY, regionMaxZ) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?);";

        try (Connection conn = db.getOrConnect();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackName.toLowerCase().replaceAll("\\s+", ""));
            ps.setString(2, min.getWorld().getName());
            ps.setString(3, type.toLowerCase());
            ps.setDouble(4, minX);
            ps.setDouble(5, minY);
            ps.setDouble(6, minZ);
            ps.setDouble(7, maxX);
            ps.setDouble(8, maxY);
            ps.setDouble(9, maxZ);

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            Bukkit.getLogger().severe("[FormulaRacing] Erro ao adicionar nova zona de DRS (" + type + "): " + e.getMessage());
            return false;
        }
    }
    /**
     * Remove todas as zonas de DRS vinculadas a uma pista específica.
     */

    public boolean clearAllDrsRegions(String trackName) {
        // Use DELETE to remove all rows that share the track name
        String sql = "DELETE FROM fr_drs WHERE trackNameWS = ?;";

        try (
                Connection conn = db.getOrConnect();
                PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, trackName);

            // Instead of just checking > 0, we execute the action.
            // If there's nothing to delete, it's not necessarily an "error".
            ps.executeUpdate();
            return true;

        } catch (SQLException e) {
            Bukkit.getLogger().severe(
                    "[FormulaRacing] Erro ao deletar regiões de DRS da pista " +
                            trackName + ": " + e.getMessage()
            );
            return false;
        }
    }


    /**
     * Salva as coordenadas da região de START (onde o carro para) no banco de dados.
     */

    public boolean deleteDRSRegionByID(int id) {
        String sql = "DELETE FROM fr_drs WHERE id = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }


    /* =======================================================
       LEADERBOARD JAVA
 ======================================================= */
}
