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

final class GimmickRepository {
    private final DatabaseManager db;

    GimmickRepository(DatabaseManager db) {
        this.db = db;
    }

    GimmickConfig readGimmick(ResultSet rs) throws SQLException {
        GimmickConfig gimmick = new GimmickConfig();
        gimmick.setId(rs.getInt("id"));
        gimmick.setName(rs.getString("name"));
        gimmick.setTrackNameWS(rs.getString("trackNameWS"));
        gimmick.setWorldName(rs.getString("worldName"));
        gimmick.setCoordinates(
            rs.getDouble("x"),
            rs.getDouble("y"),
            rs.getDouble("z")
        );
        gimmick.setPasteWithAir(rs.getBoolean("pasteWithAir"));
        gimmick.setAnnounceMessage(rs.getString("announceMessage"));
        gimmick.setEnabled(rs.getBoolean("enabled"));
        gimmick.setCreatedBy(rs.getString("createdBy"));
        gimmick.setCreatedAt(rs.getLong("createdAt"));
        return gimmick;
    }

    public List<GimmickConfig> getAllGimmicks() {
        return new ArrayList<>();
    }

    public GimmickConfig getGimmick(
        String trackNameWS,
        String name
    ) {
        return null;
    }

    /** @return the id of the new gimmick, or -1 when the insert failed. */

    public int insertGimmick(GimmickConfig gimmick) {
        return -1;
    }

    public void updateGimmick(GimmickConfig gimmick) {
    }

    /** Deletes the definition and every heat schedule pointing at it. */

    public void deleteGimmick(int gimmickId) {
    }

    public List<HeatGimmickRow> getHeatGimmicks(int heatId) {
        return new ArrayList<>();
    }

    /** @return true when a new schedule was created, false when it was updated or failed. */

    public boolean addHeatGimmick(
        int heatId,
        int gimmickId,
        int triggerLap
    ) {
        return false;
    }

    public void removeHeatGimmick(int heatId, int gimmickId) {
    }

    public void removeAllHeatGimmicks(int heatId) {
    }
}
