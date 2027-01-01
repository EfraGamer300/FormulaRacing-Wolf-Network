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

final class TeamRepository {
    private final DatabaseManager db;

    TeamRepository(DatabaseManager db) {
        this.db = db;
    }

    public int createTeam(String name, UUID creatorUUID) throws SQLException {
        String sql = "INSERT INTO fr_teams (name, creatorUUID, dateCreated) VALUES (?, ?, ?)";
        try (PreparedStatement ps = db.connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, creatorUUID == null ? null : creatorUUID.toString());
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        return -1;
    }

    public boolean deleteTeam(int teamId) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("DELETE FROM fr_team_players WHERE teamId = ?")) {
            ps.setInt(1, teamId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = db.connection.prepareStatement("DELETE FROM fr_teams WHERE id = ?")) {
            ps.setInt(1, teamId);
            return ps.executeUpdate() > 0;
        }
    }

    public List<Team> getAllTeams() throws SQLException {
        List<Team> result = new ArrayList<>();
        try (Statement stmt = db.connection.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT id, name, creatorUUID, dateCreated, tuning FROM fr_teams")) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String name = rs.getString("name");
                String creatorStr = rs.getString("creatorUUID");
                UUID creator = (creatorStr == null || creatorStr.isEmpty()) ? null : UUID.fromString(creatorStr);
                long date = rs.getLong("dateCreated");
                Team team = new Team(id, name, creator, date);
                team.setTuningJson(rs.getString("tuning"));
                result.add(team);
            }
        }
        return result;
    }

    public Team getTeam(int teamId) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("SELECT id, name, creatorUUID, dateCreated, tuning FROM fr_teams WHERE id = ?")) {
            ps.setInt(1, teamId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String creatorStr = rs.getString("creatorUUID");
                    UUID creator = (creatorStr == null || creatorStr.isEmpty()) ? null : UUID.fromString(creatorStr);
                    Team team = new Team(rs.getInt("id"), rs.getString("name"), creator, rs.getLong("dateCreated"));
                    team.setTuningJson(rs.getString("tuning"));
                    return team;
                }
            }
        }
        return null;
    }

    public Team getTeamByName(String name) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("SELECT id, name, creatorUUID, dateCreated, tuning FROM fr_teams WHERE LOWER(name) = LOWER(?)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String creatorStr = rs.getString("creatorUUID");
                    UUID creator = (creatorStr == null || creatorStr.isEmpty()) ? null : UUID.fromString(creatorStr);
                    Team team = new Team(rs.getInt("id"), rs.getString("name"), creator, rs.getLong("dateCreated"));
                    team.setTuningJson(rs.getString("tuning"));
                    return team;
                }
            }
        }
        return null;
    }

    public boolean isTeamNameAvailable(String name) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("SELECT COUNT(*) FROM fr_teams WHERE LOWER(name) = LOWER(?)")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1) == 0;
            }
        }
        return true;
    }

    public List<UUID> getTeamPlayers(int teamId) throws SQLException {
        List<UUID> result = new ArrayList<>();
        try (PreparedStatement ps = db.connection.prepareStatement("SELECT playerUUID FROM fr_team_players WHERE teamId = ?")) {
            ps.setInt(1, teamId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String s = rs.getString("playerUUID");
                    if (s != null && !s.isEmpty()) result.add(UUID.fromString(s));
                }
            }
        }
        return result;
    }

    public void addPlayerToTeam(int teamId, UUID playerUUID) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("INSERT OR IGNORE INTO fr_team_players (teamId, playerUUID) VALUES (?, ?)")) {
            ps.setInt(1, teamId);
            ps.setString(2, playerUUID.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            // MySQL fallback
            try (PreparedStatement ps = db.connection.prepareStatement("INSERT IGNORE INTO fr_team_players (teamId, playerUUID) VALUES (?, ?)")) {
                ps.setInt(1, teamId);
                ps.setString(2, playerUUID.toString());
                ps.executeUpdate();
            }
        }
    }

    public void removePlayerFromTeam(int teamId, UUID playerUUID) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("DELETE FROM fr_team_players WHERE teamId = ? AND playerUUID = ?")) {
            ps.setInt(1, teamId);
            ps.setString(2, playerUUID.toString());
            ps.executeUpdate();
        }
    }

    public int createTeamHeatEntry(int heatId, int teamId, UUID activeDriverUUID, int startPosition) throws SQLException {
        String sql = "INSERT INTO fr_team_heat_entries (heatId, teamId, activeDriverUUID, startPosition) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = db.connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, heatId);
            ps.setInt(2, teamId);
            ps.setString(3, activeDriverUUID == null ? null : activeDriverUUID.toString());
            ps.setInt(4, startPosition);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) return rs.getInt(1);
            }
        }
        return -1;
    }

    public void updateTeamHeatEntry(int dbId, UUID activeDriverUUID, int currentLap, int currentCheckpoint, int pits, int laps, boolean finished, int lastSwapLap) throws SQLException {
        String sql = "UPDATE fr_team_heat_entries SET activeDriverUUID = ?, currentLap = ?, currentCheckpoint = ?, pits = ?, laps = ?, finished = ?, lastSwapLap = ? WHERE id = ?";
        try (PreparedStatement ps = db.connection.prepareStatement(sql)) {
            ps.setString(1, activeDriverUUID == null ? null : activeDriverUUID.toString());
            ps.setInt(2, currentLap);
            ps.setInt(3, currentCheckpoint);
            ps.setInt(4, pits);
            ps.setInt(5, laps);
            ps.setInt(6, finished ? 1 : 0);
            ps.setInt(7, lastSwapLap);
            ps.setInt(8, dbId);
            ps.executeUpdate();
        }
    }

    public List<TeamHeatEntry> getTeamHeatEntries(int heatId, Heats heat) throws SQLException {
        List<TeamHeatEntry> result = new ArrayList<>();
        // Need TeamManager to resolve team name; best-effort name from fr_teams join
        String sql = "SELECT the.id, the.teamId, the.activeDriverUUID, the.currentLap, the.currentCheckpoint, the.startPosition, the.pits, the.laps, the.finished, the.lastSwapLap, the.startTime, the.endTime, t.name AS teamName " +
                     "FROM fr_team_heat_entries the LEFT JOIN fr_teams t ON the.teamId = t.id WHERE the.heatId = ?";
        try (PreparedStatement ps = db.connection.prepareStatement(sql)) {
            ps.setInt(1, heatId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int teamId = rs.getInt("teamId");
                    String teamName = rs.getString("teamName");
                    String activeStr = rs.getString("activeDriverUUID");
                    UUID active = (activeStr == null || activeStr.isEmpty()) ? null : UUID.fromString(activeStr);
                    int startPos = rs.getInt("startPosition");
                    TeamHeatEntry entry = new TeamHeatEntry(heat, teamId, teamName, active, startPos);
                    entry.setDbId(rs.getInt("id"));
                    entry.updateRaceProgress(rs.getInt("currentLap"), rs.getInt("currentCheckpoint"));
                    entry.setPits(rs.getInt("pits"));
                    entry.setLaps(rs.getInt("laps"));
                    entry.setFinished(rs.getInt("finished") == 1);
                    entry.setLastSwapLap(rs.getInt("lastSwapLap"));
                    long st = rs.getLong("startTime");
                    if (!rs.wasNull()) entry.setStartTime(st);
                    long en = rs.getLong("endTime");
                    if (!rs.wasNull()) entry.setEndTime(en);
                    result.add(entry);
                }
            }
        }
        return result;
    }

    public void removeTeamHeatEntry(int dbId) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("DELETE FROM fr_team_heat_entries WHERE id = ?")) {
            ps.setInt(1, dbId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = db.connection.prepareStatement("DELETE FROM fr_team_laps WHERE teamHeatEntryId = ?")) {
            ps.setInt(1, dbId);
            ps.executeUpdate();
        }
    }

    public void createTeamLap(int teamHeatEntryId, long lapStart, long lapEnd, boolean pitted) throws SQLException {
        try (PreparedStatement ps = db.connection.prepareStatement("INSERT INTO fr_team_laps (teamHeatEntryId, lapStart, lapEnd, pitted) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, teamHeatEntryId);
            if (lapStart > 0) ps.setLong(2, lapStart); else ps.setNull(2, Types.BIGINT);
            if (lapEnd > 0) ps.setLong(3, lapEnd); else ps.setNull(3, Types.BIGINT);
            ps.setInt(4, pitted ? 1 : 0);
            ps.executeUpdate();
        }
    }

    public List<long[]> getTeamLaps(int teamHeatEntryId) throws SQLException {
        List<long[]> result = new ArrayList<>();
        try (PreparedStatement ps = db.connection.prepareStatement("SELECT lapStart, lapEnd, pitted FROM fr_team_laps WHERE teamHeatEntryId = ?")) {
            ps.setInt(1, teamHeatEntryId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long s = rs.getLong("lapStart");
                    long e = rs.getLong("lapEnd");
                    int p = rs.getInt("pitted");
                    result.add(new long[]{s, e, p});
                }
            }
        }
        return result;
    }
}
