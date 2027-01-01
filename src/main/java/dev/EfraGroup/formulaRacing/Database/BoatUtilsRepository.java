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

final class BoatUtilsRepository {
    private final DatabaseManager db;

    BoatUtilsRepository(DatabaseManager db) {
        this.db = db;
    }

    public void setStepHigh(
        String trackNameWS,
        double stepHeight
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, stepHeight) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET stepHeight = excluded.stepHeight";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, trackNameWS);
                stmt.setDouble(2, stepHeight);
                stmt.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public Double getStepHigh(String trackNameWS) {
        String sql =
            "SELECT stepHeight FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("stepHeight");
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return null;
    }

    public void setDefaultSlipperiness(
        String trackNameWS,
        double value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, defaultSlipperiness) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET defaultSlipperiness = excluded.defaultSlipperiness";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setFallDamage(String trackNameWS, boolean value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, fallDamage) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET fallDamage = excluded.fallDamage";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setWaterElevation(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, waterElevation) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET waterElevation = excluded.waterElevation";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setJumpForce(String trackNameWS, double value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, jumpForce) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET jumpForce = excluded.jumpForce";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setGravity(String trackNameWS, double value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, gravity) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET gravity = excluded.gravity";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setYawAcceleration(
        String trackNameWS,
        double value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, yawAcceleration) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET yawAcceleration = excluded.yawAcceleration";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setForwardAcceleration(
        String trackNameWS,
        double value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, forwardAcceleration) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET forwardAcceleration = excluded.forwardAcceleration";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setBackwardAcceleration(
        String trackNameWS,
        double value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, backwardAcceleration) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET backwardAcceleration = excluded.backwardAcceleration";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    /* =======================================================
           MÉTODOS DE ESCRITA (SETTERS) E RESET
======================================================= */

    public void setTurningForwardAcceleration(
        String trackNameWS,
        double value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, turningForwardAcceleration) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET turningForwardAcceleration = excluded.turningForwardAcceleration";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setAllowAccelerationStacking(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, allowAccelerationStacking) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET allowAccelerationStacking = excluded.allowAccelerationStacking";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setUnderwaterControl(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, underwaterControl) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET underwaterControl = excluded.underwaterControl";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setSurfaceWaterControl(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, surfaceWaterControl) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET surfaceWaterControl = excluded.surfaceWaterControl";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setCoyoteTime(String trackNameWS, int value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, coyoteTime) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET coyoteTime = excluded.coyoteTime";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setInt(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setWaterJumping(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, waterJumping) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET waterJumping = excluded.waterJumping";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setSwimForce(String trackNameWS, double value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, swimForce) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET swimForce = excluded.swimForce";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setDouble(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setCollisionMode(String trackNameWS, int value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, collisionMode) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET collisionMode = excluded.collisionMode";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setInt(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setAirStepping(String trackNameWS, boolean value) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, airStepping) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET airStepping = excluded.airStepping";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setTenStepInterpolation(
        String trackNameWS,
        boolean value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, tenStepInterpolation) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET tenStepInterpolation = excluded.tenStepInterpolation";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setBoolean(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void resetBoatUtilsSettings(String trackNameWS) {
        trackNameWS = trackNameWS.toLowerCase();
        final String sql = """
            UPDATE fr_boatutils SET
                stepHeight = 0.0, defaultSlipperiness = 0.6, fallDamage = TRUE, waterElevation = FALSE,
                airControl = FALSE, jumpForce = 0.0, gravity = -0.03999999910593033, yawAcceleration = 1.0,
                forwardAcceleration = 0.04, backwardAcceleration = 0.005, turningForwardAcceleration = 0.005,
                allowAccelerationStacking = TRUE, underwaterControl = FALSE, surfaceWaterControl = FALSE,
                coyoteTime = 0, waterJumping = FALSE, swimForce = 0.0, collisionMode = 0, airStepping = FALSE,
                tenStepInterpolation = FALSE, collisionResolution = 5, customSlipperiness = NULL, perBlockSetting = NULL,
                walltapMultiplier = 0.0, jumps = 1, scale = 1.0, stepUpSlipperiness = 1.0,
                fixDoubleWaterElevation = FALSE, lateralSlipperiness = 1.0, brakeSlipperiness = 1.0,
                multiStepping = FALSE, maxSpeed = -1.0, maxSpeedResistance = 0.0, honeyCompatibility = FALSE,
                collisionFilter = NULL
            WHERE trackNameWS = ?
            """;
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    /* =======================================================
           MÉTODOS DE CONFIGURAÇÃO GERAL (BOAT UTILS)
======================================================= */

    public boolean replaceAllBoatUtilsSettings(
        String trackNameWS,
        float stepHeight,
        float defaultSlipperiness,
        boolean fallDamage,
        boolean waterElevation,
        boolean airControl,
        float jumpForce,
        double gravity,
        float yawAcceleration,
        float forwardAcceleration,
        float backwardAcceleration,
        float turningForwardAcceleration,
        boolean allowAccelerationStacking,
        boolean underwaterControl,
        boolean surfaceWaterControl,
        int coyoteTime,
        boolean waterJumping,
        float swimForce,
        int collisionMode,
        boolean airStepping,
        boolean tenStepInterpolation,
        int collisionResolution,
        String customSlipperiness,
        String perBlockSetting,
        float walltapMultiplier,
        int jumps,
        float scale,
        float stepUpSlipperiness,
        boolean fixDoubleWaterElevation,
        float lateralSlipperiness,
        float brakeSlipperiness,
        boolean multiStepping,
        float maxSpeed,
        float maxSpeedResistance,
        boolean honeyCompatibility
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        final String sql = """
            INSERT INTO fr_boatutils (
                trackNameWS, stepHeight, defaultSlipperiness, fallDamage, waterElevation, airControl,
                jumpForce, gravity, yawAcceleration, forwardAcceleration, backwardAcceleration,
                turningForwardAcceleration, allowAccelerationStacking, underwaterControl, surfaceWaterControl,
                coyoteTime, waterJumping, swimForce, collisionMode, airStepping, tenStepInterpolation,
                collisionResolution, customSlipperiness, perBlockSetting,
                walltapMultiplier, jumps, scale, stepUpSlipperiness, fixDoubleWaterElevation,
                lateralSlipperiness, brakeSlipperiness, multiStepping, maxSpeed, maxSpeedResistance,
                honeyCompatibility
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(trackNameWS) DO UPDATE SET
                stepHeight = excluded.stepHeight, defaultSlipperiness = excluded.defaultSlipperiness,
                fallDamage = excluded.fallDamage, waterElevation = excluded.waterElevation,
                airControl = excluded.airControl, jumpForce = excluded.jumpForce, gravity = excluded.gravity,
                yawAcceleration = excluded.yawAcceleration, forwardAcceleration = excluded.forwardAcceleration,
                backwardAcceleration = excluded.backwardAcceleration, turningForwardAcceleration = excluded.turningForwardAcceleration,
                allowAccelerationStacking = excluded.allowAccelerationStacking, underwaterControl = excluded.underwaterControl,
                surfaceWaterControl = excluded.surfaceWaterControl, coyoteTime = excluded.coyoteTime,
                waterJumping = excluded.waterJumping, swimForce = excluded.swimForce, collisionMode = excluded.collisionMode,
                airStepping = excluded.airStepping, tenStepInterpolation = excluded.tenStepInterpolation,
                collisionResolution = excluded.collisionResolution, customSlipperiness = excluded.customSlipperiness,
                perBlockSetting = excluded.perBlockSetting,
                walltapMultiplier = excluded.walltapMultiplier, jumps = excluded.jumps, scale = excluded.scale,
                stepUpSlipperiness = excluded.stepUpSlipperiness, fixDoubleWaterElevation = excluded.fixDoubleWaterElevation,
                lateralSlipperiness = excluded.lateralSlipperiness, brakeSlipperiness = excluded.brakeSlipperiness,
                multiStepping = excluded.multiStepping, maxSpeed = excluded.maxSpeed,
                maxSpeedResistance = excluded.maxSpeedResistance, honeyCompatibility = excluded.honeyCompatibility;
            """;

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                int i = 1;
                ps.setString(i++, trackNameWS);
                ps.setFloat(i++, stepHeight);
                ps.setFloat(i++, defaultSlipperiness);
                ps.setBoolean(i++, fallDamage);
                ps.setBoolean(i++, waterElevation);
                ps.setBoolean(i++, airControl);
                ps.setFloat(i++, jumpForce);
                ps.setDouble(i++, gravity);
                ps.setFloat(i++, yawAcceleration);
                ps.setFloat(i++, forwardAcceleration);
                ps.setFloat(i++, backwardAcceleration);
                ps.setFloat(i++, turningForwardAcceleration);
                ps.setBoolean(i++, allowAccelerationStacking);
                ps.setBoolean(i++, underwaterControl);
                ps.setBoolean(i++, surfaceWaterControl);
                ps.setInt(i++, coyoteTime);
                ps.setBoolean(i++, waterJumping);
                ps.setFloat(i++, swimForce);
                ps.setInt(i++, collisionMode);
                ps.setBoolean(i++, airStepping);
                ps.setBoolean(i++, tenStepInterpolation);
                ps.setInt(i++, collisionResolution);
                ps.setString(i++, customSlipperiness);
                ps.setString(i++, perBlockSetting);
                ps.setFloat(i++, walltapMultiplier);
                ps.setInt(i++, jumps);
                ps.setFloat(i++, scale);
                ps.setFloat(i++, stepUpSlipperiness);
                ps.setBoolean(i++, fixDoubleWaterElevation);
                ps.setFloat(i++, lateralSlipperiness);
                ps.setFloat(i++, brakeSlipperiness);
                ps.setBoolean(i++, multiStepping);
                ps.setFloat(i++, maxSpeed);
                ps.setFloat(i++, maxSpeedResistance);
                ps.setBoolean(i++, honeyCompatibility);
                ps.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
        return false;
    }

    public void applyGroupModeValues(
        String trackNameWS,
        float stepHeight,
        float defaultSlipperiness,
        boolean fallDamage,
        boolean waterElevation,
        boolean airControl,
        Float jumpForce
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        db.setStepHigh(trackNameWS, stepHeight);
        db.setDefaultSlipperiness(trackNameWS, defaultSlipperiness);
        db.setFallDamage(trackNameWS, fallDamage);
        db.setWaterElevation(trackNameWS, waterElevation);
        db.setAirControl(trackNameWS, airControl);
        if (jumpForce != null) {
            db.setJumpForce(trackNameWS, jumpForce);
        }
    }

    public void setCollisionResolution(
        String trackNameWS,
        int value
    ) {
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, collisionResolution) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET collisionResolution = excluded.collisionResolution;";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setInt(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public void setWalltapMultiplier(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, walltapMultiplier) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET walltapMultiplier = excluded.walltapMultiplier;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir walltapMultiplier para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setJumps(String trackNameWS, int value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, jumps) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET jumps = excluded.jumps;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setInt(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir jumps para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setScale(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, scale) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET scale = excluded.scale;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir scale para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setStepUpSlipperiness(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, stepUpSlipperiness) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET stepUpSlipperiness = excluded.stepUpSlipperiness;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir stepUpSlipperiness para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setFixDoubleWaterElevation(String trackNameWS, boolean value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, fixDoubleWaterElevation) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET fixDoubleWaterElevation = excluded.fixDoubleWaterElevation;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setBoolean(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir fixDoubleWaterElevation para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setLateralSlipperiness(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, lateralSlipperiness) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET lateralSlipperiness = excluded.lateralSlipperiness;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir lateralSlipperiness para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setBrakeSlipperiness(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, brakeSlipperiness) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET brakeSlipperiness = excluded.brakeSlipperiness;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir brakeSlipperiness para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setMultiStepping(String trackNameWS, boolean value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, multiStepping) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET multiStepping = excluded.multiStepping;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setBoolean(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir multiStepping para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setMaxSpeed(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, maxSpeed) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET maxSpeed = excluded.maxSpeed;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir maxSpeed para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setMaxSpeedResistance(String trackNameWS, float value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, maxSpeedResistance) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET maxSpeedResistance = excluded.maxSpeedResistance;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setFloat(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir maxSpeedResistance para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setHoneyCompatibility(String trackNameWS, boolean value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, honeyCompatibility) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET honeyCompatibility = excluded.honeyCompatibility;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setBoolean(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir honeyCompatibility para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public void setCollisionFilter(String trackNameWS, String value) {
        String sql = "INSERT INTO fr_boatutils (trackNameWS, collisionFilter) VALUES (?, ?) ON CONFLICT(trackNameWS) DO UPDATE SET collisionFilter = excluded.collisionFilter;";
        try (Connection conn = db.getOrConnect(); PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, trackNameWS);
            ps.setString(2, value);
            ps.executeUpdate();
        } catch (SQLException e) {
            db.plugin.getDebugManager().logDatabaseOperation("Erro ao definir collisionFilter para " + trackNameWS + ": " + e.getMessage());
            db.handleSqlError(e);
        }
    }

    public Double getDefaultSlipperiness(String trackNameWS) {
        String sql =
            "SELECT defaultSlipperiness FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("defaultSlipperiness");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getFallDamage(String trackNameWS) {
        String sql =
            "SELECT fallDamage FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("fallDamage");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getWaterElevation(String trackNameWS) {
        String sql =
            "SELECT waterElevation FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("waterElevation");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getJumpForce(String trackNameWS) {
        String sql = "SELECT jumpForce FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("jumpForce");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation("Database error: " + e.getMessage());
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getGravity(String trackNameWS) {
        String sql = "SELECT gravity FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("gravity");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar gravidade para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getYawAcceleration(String trackNameWS) {
        String sql =
            "SELECT yawAcceleration FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("yawAcceleration");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar aceleração de yaw para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getForwardAcceleration(String trackNameWS) {
        String sql =
            "SELECT forwardAcceleration FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("forwardAcceleration");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar aceleração frontal para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    /* =======================================================
           MÉTODOS DE FÍSICA E DUELO (CORRIGIDOS)
======================================================= */

    public Double getBackwardAcceleration(String trackNameWS) {
        String sql =
            "SELECT backwardAcceleration FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("backwardAcceleration");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar aceleração traseira para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getTurningForwardAcceleration(
        String trackNameWS
    ) {
        String sql =
            "SELECT turningForwardAcceleration FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble(
                        "turningForwardAcceleration"
                    );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar aceleração de giro frontal para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getAllowAccelerationStacking(
        String trackNameWS
    ) {
        String sql =
            "SELECT allowAccelerationStacking FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean(
                        "allowAccelerationStacking"
                    );
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar empilhamento de aceleração para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getUnderwaterControl(String trackNameWS) {
        String sql =
            "SELECT underwaterControl FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("underwaterControl");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar controle subaquático para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Integer getCoyoteTime(String trackNameWS) {
        String sql =
            "SELECT coyoteTime FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getInt("coyoteTime");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar coyote time para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getWaterJumping(String trackNameWS) {
        String sql =
            "SELECT waterJumping FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("waterJumping");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar pulo na água para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Double getSwimForce(String trackNameWS) {
        String sql = "SELECT swimForce FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getDouble("swimForce");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar força de nado para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Integer getCollisionMode(String trackNameWS) {
        String sql =
            "SELECT collisionMode FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getInt("collisionMode");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar modo de colisão para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getAirStepping(String trackNameWS) {
        String sql =
            "SELECT airStepping FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("airStepping");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar air stepping para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getTenStepInterpolation(String trackNameWS) {
        String sql =
            "SELECT tenStepInterpolation FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("tenStepInterpolation");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar interpolação de 10 passos para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Integer getCollisionResolution(String trackNameWS) {
        String sql =
            "SELECT collisionResolution FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getInt("collisionResolution");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar resolução de colisão para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public String getPerBlockSetting(String trackNameWS) {
        String sql =
            "SELECT perBlockSetting FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getString("perBlockSetting");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar configuração por bloco para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public Boolean getSurfaceWaterControl(String trackNameWS) {
        String sql =
            "SELECT surfaceWaterControl FROM fr_boatutils WHERE trackNameWS = ?";
        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getBoolean("surfaceWaterControl");
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar controle de água na superfície para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public boolean isBoatUtilsExclusive(String trackNameWS) {
        String trackNameNormalized = trackNameWS.replaceAll("\\s+", "");
        final String sql =
            "SELECT 1 FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameNormalized);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return true;
                    }
                }
            }
        } catch (SQLException e) {
            db.handleSqlError(e);
        }
        return false;
    }

    public Map<String, Object> getBoatUtilsRaw(
        String trackNameWS
    ) {
        // ✅ Remove spaces from track name for normalization
        String trackNameNormalized = trackNameWS.replaceAll("\\s+", "");
        final String sql =
            "SELECT * FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameNormalized);

                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return null;

                    Map<String, Object> map = new HashMap<>();
                    map.put("trackNameWS", rs.getString("trackNameWS"));
                    map.put("stepHeight", rs.getFloat("stepHeight"));
                    map.put(
                        "defaultSlipperiness",
                        rs.getFloat("defaultSlipperiness")
                    );
                    map.put("fallDamage", rs.getBoolean("fallDamage"));
                    map.put("waterElevation", rs.getBoolean("waterElevation"));
                    map.put("airControl", rs.getBoolean("airControl"));
                    map.put("jumpForce", rs.getFloat("jumpForce"));
                    map.put("gravity", rs.getDouble("gravity"));
                    map.put("yawAcceleration", rs.getFloat("yawAcceleration"));
                    map.put(
                        "forwardAcceleration",
                        rs.getFloat("forwardAcceleration")
                    );
                    map.put(
                        "backwardAcceleration",
                        rs.getFloat("backwardAcceleration")
                    );
                    map.put(
                        "turningForwardAcceleration",
                        rs.getFloat("turningForwardAcceleration")
                    );
                    map.put(
                        "allowAccelerationStacking",
                        rs.getBoolean("allowAccelerationStacking")
                    );
                    map.put(
                        "underwaterControl",
                        rs.getBoolean("underwaterControl")
                    );
                    map.put(
                        "surfaceWaterControl",
                        rs.getBoolean("surfaceWaterControl")
                    );
                    map.put("coyoteTime", rs.getInt("coyoteTime"));
                    map.put("waterJumping", rs.getBoolean("waterJumping"));
                    map.put("swimForce", rs.getFloat("swimForce"));
                    map.put("collisionMode", rs.getInt("collisionMode"));
                    map.put("airStepping", rs.getBoolean("airStepping"));
                    map.put(
                        "tenStepInterpolation",
                        rs.getBoolean("tenStepInterpolation")
                    );
                    map.put(
                        "collisionResolution",
                        rs.getInt("collisionResolution")
                    );
                    map.put(
                        "customSlipperiness",
                        rs.getString("customSlipperiness")
                    );
                    map.put("perBlockSetting", rs.getString("perBlockSetting"));
                    map.put("walltapMultiplier", rs.getFloat("walltapMultiplier"));
                    map.put("jumps", rs.getInt("jumps"));
                    map.put("scale", rs.getFloat("scale"));
                    map.put("stepUpSlipperiness", rs.getFloat("stepUpSlipperiness"));
                    map.put("fixDoubleWaterElevation", rs.getBoolean("fixDoubleWaterElevation"));
                    map.put("lateralSlipperiness", rs.getFloat("lateralSlipperiness"));
                    map.put("brakeSlipperiness", rs.getFloat("brakeSlipperiness"));
                    map.put("multiStepping", rs.getBoolean("multiStepping"));
                    map.put("maxSpeed", rs.getFloat("maxSpeed"));
                    map.put("maxSpeedResistance", rs.getFloat("maxSpeedResistance"));
                    map.put("honeyCompatibility", rs.getBoolean("honeyCompatibility"));
                    map.put("collisionFilter", rs.getString("collisionFilter"));

                    return map;
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao buscar boat utils brutos para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    public void setPerBlockSetting(
        String trackNameWS,
        String value
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        String sql =
            "INSERT INTO fr_boatutils (trackNameWS, perBlockSetting) VALUES (?, ?) " +
            "ON CONFLICT(trackNameWS) DO UPDATE SET perBlockSetting = excluded.perBlockSetting";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setString(2, value);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao definir configuração por bloco para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    public boolean trackHaveBoatUtils(String trackNameWS) {
        // ✅ Remove spaces from track name for normalization
        String trackNameNormalized = trackNameWS.replaceAll("\\s+", "");
        final String sql =
            "SELECT * FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameNormalized);

                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;

                    boolean modified = false;

                    // Value comparisons
                    if (
                        rs.getFloat("stepHeight") !=
                        BoatUtilsVanillaValues.STEP_HEIGHT
                    ) modified = true;
                    if (
                        rs.getFloat("defaultSlipperiness") !=
                        BoatUtilsVanillaValues.DEFAULT_SLIPPERINESS
                    ) modified = true;
                    if (
                        rs.getBoolean("fallDamage") !=
                        BoatUtilsVanillaValues.FALL_DAMAGE
                    ) modified = true;
                    if (
                        rs.getBoolean("waterElevation") !=
                        BoatUtilsVanillaValues.WATER_ELEVATION
                    ) modified = true;
                    if (
                        rs.getBoolean("airControl") !=
                        BoatUtilsVanillaValues.AIR_CONTROL
                    ) modified = true;
                    if (
                        rs.getFloat("jumpForce") !=
                        BoatUtilsVanillaValues.JUMP_FORCE
                    ) modified = true;
                    if (
                        rs.getDouble("gravity") !=
                        BoatUtilsVanillaValues.GRAVITY
                    ) modified = true;
                    if (
                        rs.getFloat("yawAcceleration") !=
                        BoatUtilsVanillaValues.YAW_ACCEL
                    ) modified = true;
                    if (
                        rs.getFloat("forwardAcceleration") !=
                        BoatUtilsVanillaValues.FORWARD_ACCEL
                    ) modified = true;
                    if (
                        rs.getFloat("backwardAcceleration") !=
                        BoatUtilsVanillaValues.BACKWARD_ACCEL
                    ) modified = true;
                    if (
                        rs.getFloat("turningForwardAcceleration") !=
                        BoatUtilsVanillaValues.TURN_FORWARD_ACCEL
                    ) modified = true;
                    if (
                        rs.getBoolean("allowAccelerationStacking") !=
                        BoatUtilsVanillaValues.ALLOW_ACCEL_STACKING
                    ) modified = true;
                    if (
                        rs.getBoolean("underwaterControl") !=
                        BoatUtilsVanillaValues.UNDERWATER_CONTROL
                    ) modified = true;
                    if (
                        rs.getBoolean("surfaceWaterControl") !=
                        BoatUtilsVanillaValues.SURFACE_WATER_CONTROL
                    ) modified = true;
                    if (
                        rs.getInt("coyoteTime") !=
                        BoatUtilsVanillaValues.COYOTE_TIME
                    ) modified = true;
                    if (
                        rs.getBoolean("waterJumping") !=
                        BoatUtilsVanillaValues.WATER_JUMPING
                    ) modified = true;
                    if (
                        rs.getFloat("swimForce") !=
                        BoatUtilsVanillaValues.SWIM_FORCE
                    ) modified = true;
                    if (
                        rs.getInt("collisionMode") !=
                        BoatUtilsVanillaValues.COLLISION_MODE
                    ) modified = true;
                    if (
                        rs.getBoolean("airStepping") !=
                        BoatUtilsVanillaValues.AIR_STEPPING
                    ) modified = true;
                    if (
                        rs.getBoolean("tenStepInterpolation") !=
                        BoatUtilsVanillaValues.TEN_STEP_INTERPOLATION
                    ) modified = true;
                    if (
                        rs.getInt("collisionResolution") !=
                        BoatUtilsVanillaValues.COLLISION_RESOLUTION
                    ) modified = true;

                    if (
                        !Objects.equals(
                            rs.getString("customSlipperiness"),
                            BoatUtilsVanillaValues.CUSTOM_SLIPPERINESS
                        )
                    ) modified = true;
                    if (
                        !Objects.equals(
                            rs.getString("perBlockSetting"),
                            BoatUtilsVanillaValues.PER_BLOCK_SETTING
                        )
                    ) modified = true;
                    if (
                        rs.getFloat("walltapMultiplier") !=
                        BoatUtilsVanillaValues.WALLTAP_MULTIPLIER
                    ) modified = true;
                    if (
                        rs.getInt("jumps") !=
                        BoatUtilsVanillaValues.JUMPS
                    ) modified = true;
                    if (
                        rs.getFloat("scale") !=
                        BoatUtilsVanillaValues.SCALE
                    ) modified = true;
                    if (
                        rs.getFloat("stepUpSlipperiness") !=
                        BoatUtilsVanillaValues.STEP_UP_SLIPPERINESS
                    ) modified = true;
                    if (
                        rs.getBoolean("fixDoubleWaterElevation") !=
                        BoatUtilsVanillaValues.FIX_DOUBLE_WATER_ELEVATION
                    ) modified = true;
                    if (
                        rs.getFloat("lateralSlipperiness") !=
                        BoatUtilsVanillaValues.LATERAL_SLIPPERINESS
                    ) modified = true;
                    if (
                        rs.getFloat("brakeSlipperiness") !=
                        BoatUtilsVanillaValues.BRAKE_SLIPPERINESS
                    ) modified = true;
                    if (
                        rs.getBoolean("multiStepping") !=
                        BoatUtilsVanillaValues.MULTI_STEPPING
                    ) modified = true;
                    if (
                        rs.getFloat("maxSpeed") !=
                        BoatUtilsVanillaValues.MAX_SPEED
                    ) modified = true;
                    if (
                        rs.getFloat("maxSpeedResistance") !=
                        BoatUtilsVanillaValues.MAX_SPEED_RESISTANCE
                    ) modified = true;
                    if (
                        rs.getBoolean("honeyCompatibility") !=
                        BoatUtilsVanillaValues.HONEY_COMPATIBILITY
                    ) modified = true;
                    if (
                        !Objects.equals(
                            rs.getString("collisionFilter"),
                            BoatUtilsVanillaValues.COLLISION_FILTER
                        )
                    ) modified = true;

                    return modified;
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "Erro ao verificar se pista " +
                        trackNameWS +
                        " tem boat utils: " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return false;
    }

    public void addCustomSlipperiness(
        String trackNameWS,
        String blockId,
        float value
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        Map<String, Float> map = db.getCustomSlipperiness(trackNameWS);
        map.put(blockId.toLowerCase(), value);
        db.saveCustomSlipperiness(trackNameWS, map);
    }

    public boolean removeCustomSlipperiness(
        String trackNameWS,
        String blockId
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        Map<String, Float> map = db.getCustomSlipperiness(trackNameWS);
        boolean removed = map.remove(blockId.toLowerCase()) != null;
        if (removed) db.saveCustomSlipperiness(trackNameWS, map);
        return removed;
    }

    public void resetCustomSlipperiness(String trackNameWS) {
        db.saveCustomSlipperiness(trackNameWS, new HashMap<>());
    }

    public Map<String, Float> getCustomSlipperiness(
        String trackNameWS
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        String sql =
            "SELECT customSlipperiness FROM fr_boatutils WHERE LOWER(trackNameWS) = LOWER(?)";
        Map<String, Float> result = new HashMap<>();

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String raw = rs.getString("customSlipperiness");
                        if (raw != null && !raw.isEmpty()) {
                            String[] entries = raw.split(",");
                            for (String entry : entries) {
                                String[] parts = entry.split(";");
                                if (parts.length == 2) {
                                    result.put(
                                        parts[0].toLowerCase(),
                                        Float.parseFloat(parts[1].trim())
                                    );
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logBoatUtils(
                    "Erro ao buscar fricção customizada para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
        return result;
    }

    /* =======================================================
     *                MÉTODOS DE TRACK FINISH LOCATIONS
     * ======================================================= */

    void saveCustomSlipperiness(
        String trackNameWS,
        Map<String, Float> map
    ) {
        trackNameWS = trackNameWS.toLowerCase();
        StringBuilder builder = new StringBuilder();

        for (var e : map.entrySet()) {
            builder
                .append(e.getKey())
                .append(";")
                .append(e.getValue())
                .append(",");
        }

        if (builder.length() > 0) builder.setLength(builder.length() - 1);

        String finalString = builder.toString();

        String sql = """
                INSERT INTO fr_boatutils (trackNameWS, customSlipperiness)
                VALUES (?, ?)
                ON CONFLICT(trackNameWS)
                DO UPDATE SET customSlipperiness = excluded.customSlipperiness;
            """;

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                ps.setString(2, finalString);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            db.plugin
                .getDebugManager()
                .logBoatUtils(
                    "Erro ao salvar fricção customizada para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            if (e instanceof SQLException) db.handleSqlError((SQLException) e);
        }
    }

    // ============================ SET ===============================

    public void setAirControl(String trackNameWS, boolean value) {
        String sql = """
                INSERT INTO fr_boatutils (trackNameWS, airControl)
                VALUES (?, ?)
                ON CONFLICT(trackNameWS)
                DO UPDATE SET airControl = excluded.airControl;
            """;

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, trackNameWS);
                stmt.setBoolean(2, value);
                stmt.executeUpdate();
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logBoatUtils(
                    "Erro ao definir controle aéreo para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
    }

    public Boolean getAirControl(String trackNameWS) {
        String sql =
            "SELECT airControl FROM fr_boatutils WHERE trackNameWS = ?";

        try {
            Connection conn = db.getOrConnect();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, trackNameWS);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        boolean value = rs.getBoolean("airControl");
                        if (rs.wasNull()) return null;
                        return value;
                    }
                }
            }
        } catch (SQLException e) {
            db.plugin
                .getDebugManager()
                .logBoatUtils(
                    "Erro ao buscar controle aéreo para " +
                        trackNameWS +
                        ": " +
                        e.getMessage()
                );
            db.handleSqlError(e);
        }
        return null;
    }

    /* =======================================================
           MÉTODOS DE GERENCIAMENTO DE EVENTOS SELECIONADOS
    ======================================================= */

    /**
     * Obtém o evento selecionado por um jogador
     */
}
