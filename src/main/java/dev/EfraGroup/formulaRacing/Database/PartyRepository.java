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

final class PartyRepository {
    private final DatabaseManager db;

    PartyRepository(DatabaseManager db) {
        this.db = db;
    }

    public void deleteAllParties() throws SQLException {
        try (
            PreparedStatement stmt = db.getOrConnect().prepareStatement(
                "DELETE FROM fr_party"
            )
        ) {
            stmt.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public boolean hasParty(UUID uuid) throws SQLException {
        String sql =
            "SELECT 1 FROM fr_party WHERE (',' || members || ',') LIKE '%,' || ? || ',%'";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, uuid.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public boolean createParty(UUID owner) throws SQLException {
        // Prevents creating a duplicate party
        if (db.hasParty(owner)) {
            return false;
        }

        String sql = "INSERT INTO fr_party (owner, members) VALUES (?, ?)";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, owner.toString());
            stmt.setString(2, owner.toString());
            stmt.executeUpdate();
            return true;
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public UUID getOwner(UUID member) throws SQLException {
        String sql =
            "SELECT owner FROM fr_party WHERE (',' || members || ',') LIKE '%,' || ? || ',%'";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, member.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next()
                    ? UUID.fromString(rs.getString("owner"))
                    : null;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public String getMembers(UUID owner) throws SQLException {
        String sql = "SELECT members FROM fr_party WHERE owner = ?";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, owner.toString());
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? rs.getString("members") : null;
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public void addMember(UUID owner, UUID member)
        throws SQLException {
        String sql =
            "UPDATE fr_party SET members = members || ',' || ? WHERE owner = ?";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, member.toString());
            stmt.setString(2, owner.toString());
            stmt.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public void removeMember(UUID owner, UUID member)
        throws SQLException {
        String sql =
            "UPDATE fr_party SET members = TRIM(REPLACE(',' || members || ',', ',' || ? || ',', ','), ',') WHERE owner = ?";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, member.toString());
            stmt.setString(2, owner.toString());
            stmt.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }

    public void disbandParty(UUID owner) throws SQLException {
        String sql = "DELETE FROM fr_party WHERE owner = ?";
        try (PreparedStatement stmt = db.getOrConnect().prepareStatement(sql)) {
            stmt.setString(1, owner.toString());
            stmt.executeUpdate();
        } catch (SQLException e) {
            db.handleSqlError(e);
            throw e;
        }
    }
}
