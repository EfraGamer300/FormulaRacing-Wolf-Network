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

public class DatabaseManager {

    // Repositories extracted from this manager (see Database/*Repository.java)
    private final DrsRepository drsRepository = new DrsRepository(this);
    private final PlayerRepository playerRepository = new PlayerRepository(this);
    private final PartyRepository partyRepository = new PartyRepository(this);
    private final CheckpointRepository checkpointRepository = new CheckpointRepository(this);
    private final TrackRepository trackRepository = new TrackRepository(this);
    private final GridCameraRepository gridCameraRepository = new GridCameraRepository(this);
    private final TimeTrialRepository timeTrialRepository = new TimeTrialRepository(this);
    private final BoatUtilsRepository boatUtilsRepository = new BoatUtilsRepository(this);
    private final DuelRepository duelRepository = new DuelRepository(this);
    private final GimmickRepository gimmickRepository = new GimmickRepository(this);
    private final PitStopRepository pitStopRepository = new PitStopRepository(this);
    private final TeamRepository teamRepository = new TeamRepository(this);

    final FormulaRacing plugin;
    Connection connection;
    final Map<String, List<RegionData>> checkpointsCache =
        new ConcurrentHashMap<>();
    final Map<String, Integer> checkpointCountCache =
        new ConcurrentHashMap<>();
    /** Bulk-loaded once from getAllTrackTags(); avoids one query per track. */
    Map<String, List<String>> trackTagsCache;
    final Map<UUID, Boolean> ttScoreboardCache =
        new ConcurrentHashMap<>();
    final Map<UUID, String> languageCache = new ConcurrentHashMap<>();
    final Map<UUID, Boolean> ttEnabledCache = new ConcurrentHashMap<>();
    final Map<UUID, Boolean> compactScoreboardCache =
        new ConcurrentHashMap<>();
    final Map<UUID, Boolean> raceProgressBarCache =
        new ConcurrentHashMap<>();
    final Map<UUID, String> playerColor1Cache =
        new ConcurrentHashMap<>();
    final Map<UUID, String> playerColor2Cache =
        new ConcurrentHashMap<>();
    final Map<UUID, Boolean> suspendedTimeTrialFlag =
        new ConcurrentHashMap<>();

    public enum DatabaseType {
        SQLITE,
        MYSQL,
    }

    DatabaseType databaseType;
    boolean isDatabaseInitialized = false; // Flag to ensure single initialization
    boolean trackSchemaReady = false;
    boolean playerTimeSchemaReady = false;

    public DatabaseManager(FormulaRacing plugin, FileManager fileManager) {
        this.plugin = plugin;

        // 1. Sets the database type
        try {
            this.databaseType = DatabaseType.valueOf(
                fileManager.getDatabaseType().toUpperCase()
            );
        } catch (IllegalArgumentException e) {
            this.databaseType = DatabaseType.SQLITE;
            plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Invalid database type in config. Using SQLite by default."
                );
        }

        // 2. Opens initial connection and initializes tables
        try {
            getOrConnect();
            plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Initial database connection established successfully (" +
                        databaseType +
                        ")."
                );
        } catch (SQLException e) {
            plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] CRITICAL FAILURE connecting to database: " +
                        e.getMessage()
                );
            // Optional: Disable plugin if database is essential
            // Bukkit.getPluginManager().disablePlugin(plugin);
        }
    }

    public synchronized Connection getOrConnect() throws SQLException {
        // 1. If the connection already exists, test if it still works
        if (connection != null && !connection.isClosed()) {
            try (Statement stmt = connection.createStatement()) {
                stmt.setQueryTimeout(1); // Quick timeout for the test
                stmt.execute("SELECT 1;");
                this.ensureTrackSchema(connection);
                this.ensurePlayerTimeSchema(connection);
                return connection; // Connection is alive, return it
            } catch (SQLException e) {
                // If SELECT 1 fails, the connection died. Close and create a new one.
                try {
                    connection.close();
                } catch (SQLException ignored) {}
            }
        }

        // 2. If we got here, it's either the first time or the old connection dropped
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.exists()) {
            dataFolder.mkdirs();
        }

        File dbFile = new File(dataFolder, plugin.getFileManager().getSQLiteFile());
        SQLException lastException = null;

        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                // Creates the SINGLE connection
                this.connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + dbFile.getAbsolutePath()
                );

                try (Statement stmt = connection.createStatement()) {
                    stmt.execute("PRAGMA journal_mode=WAL;");
                    stmt.execute("PRAGMA synchronous=NORMAL;");
                    stmt.execute("PRAGMA busy_timeout=15000;");
                }

                if (!isDatabaseInitialized) {
                    initDatabase(connection);
                    this.isDatabaseInitialized = true;
                }
                // Safety net: ensure team tables exist even if initDatabase
                // aborted midway on legacy DBs (e.g. an ALTER failing before the
                // CREATE TABLE statements run). IF NOT EXISTS makes this cheap.
                try (Statement stmt = connection.createStatement()) {
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS fr_teams (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, creatorUUID TEXT, dateCreated INTEGER, tuning TEXT)"
                    );
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS fr_team_players (teamId INTEGER NOT NULL, playerUUID TEXT NOT NULL, PRIMARY KEY(teamId, playerUUID))"
                    );
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS fr_team_heat_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, heatId INTEGER NOT NULL, teamId INTEGER NOT NULL, activeDriverUUID TEXT, currentLap INTEGER DEFAULT 0, currentCheckpoint INTEGER DEFAULT 0, startPosition INTEGER DEFAULT 0, pits INTEGER DEFAULT 0, laps INTEGER DEFAULT 0, finished INTEGER DEFAULT 0, lastSwapLap INTEGER DEFAULT -1, startTime INTEGER, endTime INTEGER)"
                    );
                    stmt.executeUpdate(
                        "CREATE TABLE IF NOT EXISTS fr_team_laps (id INTEGER PRIMARY KEY AUTOINCREMENT, teamHeatEntryId INTEGER NOT NULL, lapStart INTEGER, lapEnd INTEGER, pitted INTEGER NOT NULL DEFAULT 0)"
                    );
                } catch (SQLException ignored) {}
                this.ensureTrackSchema(connection);
                this.ensurePlayerTimeSchema(connection);

                return connection;
            } catch (SQLException e) {
                lastException = e;
                if (
                    e.getMessage() != null &&
                    (e.getMessage().contains("database is locked") ||
                        e.getMessage().contains("SQLITE_BUSY"))
                ) {
                    try {
                        Thread.sleep(50L * attempt);
                    } catch (InterruptedException ignored) {}
                    continue;
                }
                throw e;
            }
        }
        throw lastException != null
            ? lastException
            : new SQLException("Não foi possível obter conexão SQLite");
    }

    private void initDatabase(Connection conn) {
        try {
            conn.setAutoCommit(false);
            try (Statement stmt = conn.createStatement()) {
                // 1. Global Table Configurations (Cameras, Tracks, Regions)
                stmt.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS fr_cameras (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        trackNameWS TEXT DEFAULT NULL,
                        worldName TEXT NOT NULL,
                        x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                        yaw REAL NOT NULL, pitch REAL NOT NULL
                    )"""
                );
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN cam_index INTEGER DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN min_x REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN min_y REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN min_z REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN max_x REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN max_y REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN max_z REAL DEFAULT NULL"); } catch (SQLException ignored) {}
                try { stmt.executeUpdate("ALTER TABLE fr_cameras ADD COLUMN label TEXT DEFAULT NULL"); } catch (SQLException ignored) {}
                try {
                    stmt.executeUpdate("UPDATE fr_player_times SET plataforma = 'JAVA' WHERE plataforma = 'Java'");
                } catch (SQLException ignored) {}
                // Teams
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS fr_teams (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, creatorUUID TEXT, dateCreated INTEGER, tuning TEXT)"
                );
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS fr_team_players (teamId INTEGER NOT NULL, playerUUID TEXT NOT NULL, PRIMARY KEY(teamId, playerUUID))"
                );
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS fr_team_heat_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, heatId INTEGER NOT NULL, teamId INTEGER NOT NULL, activeDriverUUID TEXT, currentLap INTEGER DEFAULT 0, currentCheckpoint INTEGER DEFAULT 0, startPosition INTEGER DEFAULT 0, pits INTEGER DEFAULT 0, laps INTEGER DEFAULT 0, finished INTEGER DEFAULT 0, lastSwapLap INTEGER DEFAULT -1, startTime INTEGER, endTime INTEGER)"
                );
                stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS fr_team_laps (id INTEGER PRIMARY KEY AUTOINCREMENT, teamHeatEntryId INTEGER NOT NULL, lapStart INTEGER, lapEnd INTEGER, pitted INTEGER NOT NULL DEFAULT 0)"
                );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_tracks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    trackName TEXT NOT NULL,
                    trackNameWS TEXT DEFAULT NULL,
                    uuid TEXT NOT NULL,
                    description TEXT,
                    creatorName TEXT,
                    creatorUUID TEXT,
                    spawnPoint_x REAL, spawnPoint_y REAL, spawnPoint_z REAL,
                    spawnPoint_yaw REAL, spawnPoint_pitch REAL,
                    finishAll_x REAL, finishAll_y REAL, finishAll_z REAL,
                    finishAll_yaw REAL, finishAll_pitch REAL,
                    worldName TEXT, icon_name TEXT, open INTEGER DEFAULT 0,
                    TAGS TEXT DEFAULT '',
                    DIFFICULTY TEXT DEFAULT '',
                    gridsPerRow INTEGER DEFAULT 0,
                    minVersion TEXT DEFAULT NULL,
                    contributors TEXT DEFAULT ''
                )"""
            );
            ensureTrackMinVersionColumn(connection);
            ensureTrackGridsPerRowColumn(connection);

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_track_finish_positions (
                    trackNameWS TEXT NOT NULL,
                    position INTEGER NOT NULL,
                    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                    yaw REAL NOT NULL, pitch REAL NOT NULL, worldName TEXT,
                    PRIMARY KEY (trackNameWS, position)
                )"""
            );

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_track_medals (
                    trackNameWS TEXT NOT NULL,
                    medal TEXT NOT NULL,
                    time_seconds REAL NOT NULL,
                    PRIMARY KEY (trackNameWS, medal)
                )"""
            );

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_player_medals (
                    player_uuid TEXT NOT NULL,
                    trackNameWS TEXT NOT NULL,
                    medal TEXT NOT NULL,
                    time_seconds REAL NOT NULL,
                    achieved_at INTEGER DEFAULT NULL,
                    PRIMARY KEY (player_uuid, trackNameWS, medal)
                )"""
            );
            try {
                stmt.executeUpdate("ALTER TABLE fr_player_medals ADD COLUMN achieved_at INTEGER DEFAULT NULL");
            } catch (SQLException ignored) {}

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_regions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    trackNameWS TEXT DEFAULT NULL,
                    regionType TEXT, regionShape TEXT, worldName TEXT,
                    min_x REAL, min_y REAL, min_z REAL,
                    max_x REAL, max_y REAL, max_z REAL,
                    points TEXT
                )"""
            );
            
            try {
                stmt.executeUpdate("ALTER TABLE fr_regions ADD COLUMN regionShape TEXT DEFAULT 'AABB'");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE fr_regions ADD COLUMN points TEXT");
            } catch (SQLException ignored) {}

            // 2. Official Race System (Events, Rounds, Heats, Drivers, Laps)
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_events (id INTEGER PRIMARY KEY AUTOINCREMENT, creatorUUID TEXT NOT NULL, name TEXT NOT NULL, trackNameWS TEXT DEFAULT NULL, creationTime INTEGER DEFAULT NULL, state TEXT NOT NULL, openSign INTEGER NOT NULL DEFAULT 1)"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_rounds (id INTEGER PRIMARY KEY AUTOINCREMENT, eventId INTEGER NOT NULL, roundIndex INTEGER NOT NULL DEFAULT 1, type TEXT DEFAULT NULL, state TEXT NOT NULL)"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_heats (id INTEGER PRIMARY KEY AUTOINCREMENT, roundId INTEGER NOT NULL, heatNumber INTEGER NOT NULL, state TEXT NOT NULL, startTime INTEGER DEFAULT NULL, endTime INTEGER DEFAULT NULL, fastestLapUUID TEXT, totalLaps INTEGER DEFAULT NULL, totalPitstops INTEGER DEFAULT NULL, timeLimit INTEGER DEFAULT NULL, startDelay INTEGER DEFAULT NULL, maxDrivers INTEGER DEFAULT NULL, lonely INTEGER DEFAULT NULL, canReset INTEGER DEFAULT NULL, lapReset INTEGER DEFAULT NULL, colisao TEXT DEFAULT 'DISABLED', drs INTEGER DEFAULT 0, driverswap INTEGER DEFAULT 0, drsdowntime REAL DEFAULT 0.0, drsdownpower REAL DEFAULT 0.0, reversegrid INTEGER DEFAULT 0, ghostingdelta REAL DEFAULT 0.0, pushtopass INTEGER DEFAULT 0, pushtopasspower REAL DEFAULT 0.0, realistc INTEGER DEFAULT 0, eliminationInterval INTEGER DEFAULT 30, minimumDrivers INTEGER DEFAULT 2, rowStartDelay INTEGER DEFAULT 0, finalRaceTimeout INTEGER DEFAULT 120, ers INTEGER DEFAULT 0, heatconfig TEXT DEFAULT NULL)"
            );
            // Idempotent ALTER TABLE columns for existing databases
            String[] heatAlterColumns = {
                "ALTER TABLE fr_heats ADD COLUMN colisao TEXT DEFAULT 'DISABLED'",
                "ALTER TABLE fr_heats ADD COLUMN drs INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN driverswap INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN drsdowntime REAL DEFAULT 0.0",
                "ALTER TABLE fr_heats ADD COLUMN drsdownpower REAL DEFAULT 0.0",
                "ALTER TABLE fr_heats ADD COLUMN reversegrid INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN ghostingdelta REAL DEFAULT 0.0",
                "ALTER TABLE fr_heats ADD COLUMN pushtopass INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN pushtopasspower REAL DEFAULT 0.0",
                "ALTER TABLE fr_heats ADD COLUMN realistc INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN eliminationInterval INTEGER DEFAULT 30",
                "ALTER TABLE fr_heats ADD COLUMN minimumDrivers INTEGER DEFAULT 2",
                "ALTER TABLE fr_heats ADD COLUMN rowStartDelay INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN finalRaceTimeout INTEGER DEFAULT 120",
                "ALTER TABLE fr_heats ADD COLUMN ers INTEGER DEFAULT 0",
                "ALTER TABLE fr_heats ADD COLUMN heatconfig TEXT DEFAULT NULL",
            };
            for (String alterSql : heatAlterColumns) {
                try {
                    stmt.executeUpdate(alterSql);
                } catch (SQLException ignored) {}
            }
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_drivers (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL, heatId INTEGER NOT NULL, position INTEGER NOT NULL, startPosition INTEGER NOT NULL, startTime INTEGER, endTime INTEGER, pitstops INTEGER, qualifyingTime INTEGER)"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_laps (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL, heatId INTEGER NOT NULL, tracknameWS TEXT NOT NULL, lapStart INTEGER, lapEnd INTEGER, pitted INTEGER NOT NULL DEFAULT 0)"
            );
            // Teams
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_teams (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL UNIQUE, creatorUUID TEXT, dateCreated INTEGER, tuning TEXT)"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_team_players (teamId INTEGER NOT NULL, playerUUID TEXT NOT NULL, PRIMARY KEY(teamId, playerUUID))"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_team_heat_entries (id INTEGER PRIMARY KEY AUTOINCREMENT, heatId INTEGER NOT NULL, teamId INTEGER NOT NULL, activeDriverUUID TEXT, currentLap INTEGER DEFAULT 0, currentCheckpoint INTEGER DEFAULT 0, startPosition INTEGER DEFAULT 0, pits INTEGER DEFAULT 0, laps INTEGER DEFAULT 0, finished INTEGER DEFAULT 0, lastSwapLap INTEGER DEFAULT -1, startTime INTEGER, endTime INTEGER)"
            );
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_team_laps (id INTEGER PRIMARY KEY AUTOINCREMENT, teamHeatEntryId INTEGER NOT NULL, lapStart INTEGER, lapEnd INTEGER, pitted INTEGER NOT NULL DEFAULT 0)"
            );

            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_event_signups (id INTEGER PRIMARY KEY AUTOINCREMENT, eventId INTEGER NOT NULL, uuid TEXT NOT NULL, type TEXT NOT NULL DEFAULT 'SUBSCRIBER', subscriptionTime INTEGER NOT NULL, confirmed INTEGER NOT NULL DEFAULT 0)"
            );
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_event_signups ADD COLUMN type TEXT NOT NULL DEFAULT 'SUBSCRIBER'"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_event_signups ADD COLUMN confirmed INTEGER NOT NULL DEFAULT 0"
                );
            } catch (SQLException ignored) {}

            // Soft-delete columns
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_events ADD COLUMN isRemoved INTEGER NOT NULL DEFAULT 0"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_rounds ADD COLUMN isRemoved INTEGER NOT NULL DEFAULT 0"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_heats ADD COLUMN isRemoved INTEGER NOT NULL DEFAULT 0"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_drivers ADD COLUMN isRemoved INTEGER NOT NULL DEFAULT 0"
                );
            } catch (SQLException ignored) {}

            // 3. BoatUtils and Checkpoints
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_boatutils (
                    trackNameWS TEXT PRIMARY KEY,
                    stepHeight REAL DEFAULT 1.25,
                    defaultSlipperiness REAL DEFAULT 0.6,
                    fallDamage BOOLEAN DEFAULT TRUE,
                    waterElevation BOOLEAN DEFAULT FALSE,
                    airControl BOOLEAN DEFAULT TRUE,
                    jumpForce REAL DEFAULT 0.36,
                    gravity DOUBLE DEFAULT -0.03999999910593033,
                    yawAcceleration REAL DEFAULT 1.0,
                    forwardAcceleration REAL DEFAULT 0.04,
                    backwardAcceleration REAL DEFAULT 0.005,
                    turningForwardAcceleration REAL DEFAULT 0.005,
                    allowAccelerationStacking BOOLEAN DEFAULT TRUE,
                    underwaterControl BOOLEAN DEFAULT TRUE,
                    surfaceWaterControl BOOLEAN DEFAULT TRUE,
                    coyoteTime INT DEFAULT 0,
                    waterJumping BOOLEAN DEFAULT TRUE,
                    swimForce REAL DEFAULT 0.0,
                    collisionMode SMALLINT DEFAULT 0,
                    airStepping BOOLEAN DEFAULT FALSE,
                    tenStepInterpolation BOOLEAN DEFAULT FALSE,
                    collisionResolution TINYINT DEFAULT 5,
                    customSlipperiness TEXT DEFAULT NULL,
                    perBlockSetting TEXT DEFAULT NULL,
                    walltapMultiplier REAL DEFAULT 0.0,
                    jumps INT DEFAULT 1,
                    scale REAL DEFAULT 1.0,
                    stepUpSlipperiness REAL DEFAULT 1.0,
                    fixDoubleWaterElevation BOOLEAN DEFAULT FALSE,
                    lateralSlipperiness REAL DEFAULT 1.0,
                    brakeSlipperiness REAL DEFAULT 1.0,
                    multiStepping BOOLEAN DEFAULT FALSE,
                    maxSpeed REAL DEFAULT -1.0,
                    maxSpeedResistance REAL DEFAULT 0.0,
                    honeyCompatibility BOOLEAN DEFAULT FALSE,
                    collisionFilter TEXT DEFAULT NULL,
                    minObuVersion INT DEFAULT 1
                )"""
            );
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN walltapMultiplier REAL DEFAULT 0.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN jumps INT DEFAULT 1;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN scale REAL DEFAULT 1.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN stepUpSlipperiness REAL DEFAULT 1.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN fixDoubleWaterElevation BOOLEAN DEFAULT FALSE;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN lateralSlipperiness REAL DEFAULT 1.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN brakeSlipperiness REAL DEFAULT 1.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN multiStepping BOOLEAN DEFAULT FALSE;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN maxSpeed REAL DEFAULT -1.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN maxSpeedResistance REAL DEFAULT 0.0;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN honeyCompatibility BOOLEAN DEFAULT FALSE;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN collisionFilter TEXT DEFAULT NULL;");
            } catch (SQLException ignored) {}
            try {
                stmt.execute("ALTER TABLE fr_boatutils ADD COLUMN minObuVersion INT DEFAULT 1;");
            } catch (SQLException ignored) {}

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_checkpoint (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    trackNameWS TEXT DEFAULT NULL,
                    checkpointId INTEGER NOT NULL,
                    worldName TEXT NOT NULL,
                    shape TEXT DEFAULT 'AABB',
                    points TEXT,
                    min_x REAL NOT NULL, min_y REAL NOT NULL, min_z REAL NOT NULL,
                    max_x REAL NOT NULL, max_y REAL NOT NULL, max_z REAL NOT NULL
                )"""
            );

            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_checkpoint ADD COLUMN shape TEXT DEFAULT 'AABB'"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate(
                    "ALTER TABLE fr_checkpoint ADD COLUMN points TEXT"
                );
            } catch (SQLException ignored) {}

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_checkpoint_times (
                    timetrial_id INTEGER NOT NULL,
                    player_uuid TEXT NOT NULL,
                    trackNameWS TEXT DEFAULT NULL,
                    checkpointId INTEGER NOT NULL,
                    time REAL NOT NULL,
                    PRIMARY KEY (player_uuid, trackNameWS, checkpointId)
                )"""
            );

            stmt.executeUpdate("DROP TABLE IF EXISTS fr_timetrial_duels");
            stmt.executeUpdate("DROP TABLE IF EXISTS fr_timetrial_dueltimes");
            stmt.executeUpdate(
                "DROP TABLE IF EXISTS fr_timetrial_duel_players"
            );

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_timetrial_duels_checkpoint_times (
                    timetrial_id INTEGER NOT NULL,
                    duel_id INTEGER NOT NULL,
                    player_uuid TEXT NOT NULL,
                    trackNameWS TEXT DEFAULT NULL,
                    checkpointId INTEGER NOT NULL,
                    time REAL NOT NULL,
                    PRIMARY KEY (player_uuid, trackNameWS, checkpointId)
                )"""
            );
            // 4. DUEL System
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_timetrial_duels (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    owner VARCHAR(36) NOT NULL,
                    trackNameWS VARCHAR(64) NOT NULL,
                    started_in TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    finished_in TIMESTAMP NULL,
                    laps INT DEFAULT 1,
                    time_limit DOUBLE DEFAULT 0,
                    lonely BOOLEAN DEFAULT TRUE,
                    state VARCHAR(20) DEFAULT 'WAITING',
                    winner VARCHAR(36) NULL
                )"""
            );
            try {
                stmt.execute(
                    "ALTER TABLE fr_players ADD COLUMN lang STRING DEFAULT NULL;"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.execute(
                    "ALTER TABLE fr_players ADD COLUMN selectedHeat INTEGER DEFAULT NULL;"
                );
            } catch (SQLException ignored) {}
            try {
                stmt.execute(
                    "ALTER TABLE fr_players ADD COLUMN raceProgressBar INTEGER DEFAULT 1;"
                );
            } catch (SQLException ignored) {}

            // Safe migration for the winner column
            try {
                stmt.execute(
                    "ALTER TABLE fr_timetrial_duels ADD COLUMN winner VARCHAR(36) NULL;"
                );
            } catch (SQLException ignored) {}

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_timetrial_dueltimes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    duel_id INTEGER NOT NULL,
                    playerName VARCHAR(36) NOT NULL,
                    time DOUBLE DEFAULT 0,
                    checkpointsReached INT DEFAULT 0,
                    finished BOOLEAN DEFAULT FALSE,
                    FOREIGN KEY (duel_id) REFERENCES fr_timetrial_duels(id) ON DELETE CASCADE
                )"""
            );

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_timetrial_duel_players (
                     duel_id INTEGER PRIMARY KEY,
                     players TEXT NOT NULL,
                     FOREIGN KEY (duel_id) REFERENCES fr_timetrial_duels(id) ON DELETE CASCADE
                )"""
            );
            try {
                stmt.executeUpdate("DROP TABLE IF EXISTS fr_drs;");
            } catch (SQLException ignored) {}
            // 5. Player and Time System (Time Trial)
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_player_times (
                     id INTEGER PRIMARY KEY AUTOINCREMENT,
                     trackNameWS TEXT NOT NULL,
                     player_uuid TEXT NOT NULL,
                     player_name TEXT NOT NULL,
                     bestTime REAL DEFAULT 0,
                     checkpointsReached INTEGER DEFAULT 0,
                     finished BOOLEAN DEFAULT FALSE,
                    plataforma TEXT DEFAULT 'JAVA',
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    official_ticks INTEGER DEFAULT NULL,
                    display_millis INTEGER DEFAULT NULL,
                    timing_source TEXT DEFAULT 'LEGACY',
                    run_id TEXT
                )"""
            );
            ensurePlayerTimeColumns(stmt);
            migratePlayerTimes(stmt);

            stmt.executeUpdate(
                    "CREATE TABLE IF NOT EXISTS fr_drs (" +
                            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                            "trackNameWS TEXT NOT NULL, " +
                            "regionMinX REAL, regionMinY REAL, regionMinZ REAL, " +
                            "regionMaxX REAL, regionMaxY REAL, regionMaxZ REAL, " +
                            "world TEXT NOT NULL, " + // <-- Comma added here
                            "type TEXT NOT NULL" +     // <-- Now the type goes in a separate column
                            ");"
            );

            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_players (
                    uuid TEXT PRIMARY KEY,
                    displayName TEXT NOT NULL,
                    color1 TEXT, color2 TEXT,
                    timetrialScoreboard INTEGER DEFAULT 1,
                    baseBoat INTEGER DEFAULT 1,
                    timetrial INTEGER DEFAULT 1,
                    announceCheckpoint INTEGER DEFAULT 1,
                    announceLap INTEGER DEFAULT 1,
                    compactScoreboard INTEGER DEFAULT 0,
                    raceProgressBar INTEGER DEFAULT 1,
                    music INTEGER DEFAULT 1,
                    animation INTEGER DEFAULT 1,
                    horn INTEGER DEFAULT 1,
                    hat INTEGER DEFAULT 1,
                    boots INTEGER DEFAULT 1,
                    lastKnownTrackz TEXT,
                    lonelyMode INTEGER DEFAULT 0,
                    selectedEvent TEXT DEFAULT NULL,
                    selectedHeat INTEGER DEFAULT NULL,
                    lang TEXT DEFAULT NULL
                )"""
            );

            // 6. Others
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_holograms (trackNameWS TEXT PRIMARY KEY, world TEXT, x REAL, y REAL, z REAL, java_enabled INTEGER DEFAULT 1, bedrock_enabled INTEGER DEFAULT 1, bedrock_world TEXT, bedrock_x REAL, bedrock_y REAL, bedrock_z REAL)"
            );
            // Migration: add bedrock columns if missing (older databases)
            migrateHologramTable(stmt);
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_duel_elo (" +
                "uuid TEXT PRIMARY KEY, elo INTEGER DEFAULT 1200, wins INTEGER DEFAULT 0, losses INTEGER DEFAULT 0)"
            );
            // Migration for existing databases that lack toggle columns
            try {
                stmt.executeUpdate("ALTER TABLE fr_holograms ADD COLUMN java_enabled INTEGER DEFAULT 1");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE fr_holograms ADD COLUMN bedrock_enabled INTEGER DEFAULT 1");
            } catch (SQLException ignored) {}
            stmt.executeUpdate(
                "CREATE TABLE IF NOT EXISTS fr_party (id INTEGER PRIMARY KEY AUTOINCREMENT, owner TEXT NOT NULL UNIQUE, members TEXT NOT NULL)"
            );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_grid_positions (
                    id INTEGER NOT NULL,
                    trackNameWS TEXT DEFAULT NULL,
                    positionIndex INTEGER NOT NULL,
                    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                    yaw REAL NOT NULL, pitch REAL NOT NULL, world TEXT,
                    PRIMARY KEY (id, trackNameWS),
                    UNIQUE (positionIndex, trackNameWS)
                )"""
            );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_qualigrid_positions (
                    id INTEGER NOT NULL,
                    trackNameWS TEXT DEFAULT NULL,
                    positionIndex INTEGER NOT NULL,
                    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                    yaw REAL NOT NULL, pitch REAL NOT NULL, world TEXT,
                    PRIMARY KEY (id, trackNameWS),
                    UNIQUE (positionIndex, trackNameWS)
                )"""
            );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_pit_lanes (
                    trackNameWS TEXT NOT NULL,
                    pitId INTEGER NOT NULL,
                    minX REAL NOT NULL, minY REAL NOT NULL, minZ REAL NOT NULL,
                    maxX REAL NOT NULL, maxY REAL NOT NULL, maxZ REAL NOT NULL,
                    world TEXT NOT NULL,
                    PRIMARY KEY (trackNameWS, pitId)
                )"""
            );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_pit_stops (
                    trackNameWS TEXT NOT NULL PRIMARY KEY,
                    entryMinX REAL, entryMinY REAL, entryMinZ REAL,
                    entryMaxX REAL, entryMaxY REAL, entryMaxZ REAL,
                    exitMinX REAL, exitMinY REAL, exitMinZ REAL,
                    exitMaxX REAL, exitMaxY REAL, exitMaxZ REAL,
                    world TEXT NOT NULL
                )"""
            );

            // Gimmicks: definition lives per track, the schedule links it to a heat.
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_gimmicks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    trackNameWS TEXT NOT NULL,
                    worldName TEXT NOT NULL,
                    x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                    pasteWithAir BOOLEAN NOT NULL DEFAULT 0,
                    announceMessage TEXT DEFAULT NULL,
                    enabled BOOLEAN NOT NULL DEFAULT 1,
                    createdBy TEXT DEFAULT NULL,
                    createdAt BIGINT DEFAULT 0
                )"""
            );
            stmt.executeUpdate(
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_fr_gimmicks_track_name ON fr_gimmicks (trackNameWS, name)"
            );
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS fr_heat_gimmicks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    heatId INTEGER NOT NULL,
                    gimmickId INTEGER NOT NULL,
                    triggerLap INTEGER NOT NULL
                )"""
            );
            stmt.executeUpdate(
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_fr_heat_gimmicks ON fr_heat_gimmicks (heatId, gimmickId)"
            );

            // MIGRATION: ensures all new columns exist (in case the table is old)
            String[] newColumns = {
                "entryMinX",
                "entryMinY",
                "entryMinZ",
                "entryMaxX",
                "entryMaxY",
                "entryMaxZ",
                "exitMinX",
                "exitMinY",
                "exitMinZ",
                "exitMaxX",
                "exitMaxY",
                "exitMaxZ",
            };
            for (String col : newColumns) {
                try {
                    stmt.executeUpdate(
                        "ALTER TABLE fr_pit_stops ADD COLUMN " + col + " REAL"
                    );
                } catch (SQLException ignored) {
                    // Column already exists – ignore
                }
            }

            // [NEW] Adds columns for the "Pit Area"
            String[] areaColumns = {
                "areaMinX",
                "areaMinY",
                "areaMinZ",
                "areaMaxX",
                "areaMaxY",
                "areaMaxZ",
            };
            for (String col : areaColumns) {
                try {
                    stmt.executeUpdate(
                        "ALTER TABLE fr_pit_stops ADD COLUMN " + col + " REAL"
                    );
                } catch (SQLException ignored) {
                    // Column already exists – ignore
                }
            }

            // Adds game_time column to the fr_tracks table
            try {
                stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN game_time INTEGER DEFAULT NULL");
            } catch (SQLException ignored) {}

            ensureTrackTagsColumn(conn);
            ensureTrackContributorsColumn(conn);
            ensureTrackDifficultyColumn(conn);

            // Adds icon_amount and icon_meta columns to fr_tracks
            try {
                stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN icon_amount INTEGER DEFAULT 1");
            } catch (SQLException ignored) {}
            try {
                stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN icon_meta TEXT DEFAULT NULL");
            } catch (SQLException ignored) {}

            // [NEW] Adds columns for "Start Region" to the fr_pit_stops table
            String[] startColumns = {
                "startMinX",
                "startMinY",
                "startMinZ",
                "startMaxX",
                "startMaxY",
                "startMaxZ",
            };
            for (String col : startColumns) {
                try {
                    stmt.executeUpdate(
                        "ALTER TABLE fr_pit_stops ADD COLUMN " + col + " REAL"
                    );
                } catch (SQLException ignored) {
                    // Column already exists – ignore
                }
            }

            // [NEW] Adds columns for "finishAll" to the fr_tracks table
            String[] finishAllColumns = {
                "finishAll_x",
                "finishAll_y",
                "finishAll_z",
                "finishAll_yaw",
                "finishAll_pitch",
            };
            for (String col : finishAllColumns) {
                try {
                    stmt.executeUpdate(
                        "ALTER TABLE fr_tracks ADD COLUMN " +
                            col +
                            " REAL DEFAULT NULL"
                    );
                } catch (SQLException ignored) {}
            }

            // Normalizes all boatutils to lowercase (removes duplicates with uppercase)
            stmt.executeUpdate("DELETE FROM fr_boatutils WHERE trackNameWS != LOWER(trackNameWS)");

            plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Tabelas do banco de dados verificadas com sucesso."
                );
            }
            conn.commit();
        } catch (SQLException e) {
            plugin
                .getDebugManager()
                .logDatabaseOperation(
                    "[FormulaRacing] Erro crítico ao criar tabelas: " +
                        e.getMessage()
                );
            try {
                conn.rollback();
            } catch (SQLException ignored) {}
        } finally {
            try {
                conn.setAutoCommit(true);
            } catch (SQLException ignored) {}
        }
    }

   private synchronized void ensureTrackSchema(Connection conn) throws SQLException {
       if (this.trackSchemaReady) {
           return;
       }
       ensureTrackMinVersionColumn(conn);
       ensureTrackGridsPerRowColumn(conn);
       this.trackSchemaReady = true;
   }

   private synchronized void ensurePlayerTimeSchema(Connection conn) throws SQLException {
       if (this.playerTimeSchemaReady) {
           return;
       }
       try (Statement stmt = conn.createStatement()) {
           ensurePlayerTimeColumns(stmt);
           migratePlayerTimes(stmt);
       }
       this.playerTimeSchemaReady = true;
   }

   /** Idempotently adds the official-time columns to fr_player_times. */
   private void ensurePlayerTimeColumns(Statement stmt) {
       String[] columns = {
           "ALTER TABLE fr_player_times ADD COLUMN official_ticks INTEGER DEFAULT NULL",
           "ALTER TABLE fr_player_times ADD COLUMN display_millis INTEGER DEFAULT NULL",
           "ALTER TABLE fr_player_times ADD COLUMN timing_source TEXT DEFAULT 'LEGACY'",
           "ALTER TABLE fr_player_times ADD COLUMN run_id TEXT"
       };
       for (String sql : columns) {
           try {
               stmt.executeUpdate(sql);
           } catch (SQLException ignored) {
               // The column already exists.
           }
       }

       try {
           stmt.executeUpdate(
               "CREATE INDEX IF NOT EXISTS idx_fr_player_times_official " +
               "ON fr_player_times(trackNameWS, finished, official_ticks, display_millis, bestTime)"
           );
       } catch (SQLException ignored) {
           // Some MySQL installations do not support IF NOT EXISTS for indexes.
           try {
               stmt.executeUpdate(
                   "CREATE INDEX idx_fr_player_times_official " +
                   "ON fr_player_times(trackNameWS, finished, official_ticks, display_millis, bestTime)"
               );
           } catch (SQLException ignoredAgain) {
               // An equivalent index may already exist.
           }
       }

       try {
           stmt.executeUpdate(
               "CREATE UNIQUE INDEX IF NOT EXISTS idx_fr_player_times_run_id " +
               "ON fr_player_times(run_id)"
           );
       } catch (SQLException ignored) {
           // MySQL and SQLite both allow multiple NULL values in a UNIQUE index.
           try {
               stmt.executeUpdate(
                   "CREATE UNIQUE INDEX idx_fr_player_times_run_id " +
                   "ON fr_player_times(run_id)"
               );
           } catch (SQLException ignoredAgain) {
               // An equivalent index may already exist.
           }
       }
   }

   /** Backfills derived values for pre-official-time rows without changing bestTime. */
   private void migratePlayerTimes(Statement stmt) {
       try {
           stmt.executeUpdate(
               "UPDATE fr_player_times SET " +
                   "official_ticks = COALESCE(official_ticks, ROUND(bestTime * 20)), " +
                   "display_millis = COALESCE(display_millis, ROUND(bestTime * 1000)), " +
                   "timing_source = COALESCE(timing_source, 'LEGACY') " +
               "WHERE bestTime > 0 AND " +
                   "(official_ticks IS NULL OR display_millis IS NULL OR timing_source IS NULL) AND " +
                   "(timing_source IS NULL OR timing_source = 'LEGACY')"
           );
       } catch (SQLException ignored) {
           // A missing/unsupported cast or older schema must not block startup.
       }
   }

   /** SQL expressions that provide the official tick/display values or their legacy fallback. */
   static String officialTicksExpression(String prefix) {
       return "COALESCE(" + prefix + "official_ticks, ROUND(" + prefix + "bestTime * 20))";
   }

   static String displayMillisExpression(String prefix) {
       return "COALESCE(" + prefix + "display_millis, ROUND(" + prefix + "bestTime * 1000))";
   }

   /** SQL ordering that keeps official ticks first and legacy bestTime as fallback. */
   static String officialOrderBy(String prefix) {
       return officialTicksExpression(prefix) + " ASC, " +
           displayMillisExpression(prefix) + " ASC, " +
           prefix + "bestTime ASC, " +
           prefix + "id ASC";
   }

   static OfficialTime officialTimeFromResultSet(
       ResultSet rs,
       String ticksColumn,
       String displayColumn,
       String sourceColumn,
       String runIdColumn
   ) throws SQLException {
       double bestTime = rs.getDouble("bestTime");
       if (rs.wasNull()) bestTime = 0.0;

       Integer officialTicks = rs.getInt(ticksColumn);
       if (rs.wasNull()) {
           officialTicks = (int) Math.max(0L, Math.round(bestTime * 20.0));
       }
       Integer displayMillis = rs.getInt(displayColumn);
       if (rs.wasNull()) {
           displayMillis = (int) Math.max(0L, Math.round(bestTime * 1000.0));
       }
       String source = rs.getString(sourceColumn);
       if (source == null || source.isBlank()) source = "LEGACY";

       UUID runId = null;
       String runIdValue = rs.getString(runIdColumn);
       if (runIdValue != null && !runIdValue.isBlank()) {
           try {
               runId = UUID.fromString(runIdValue);
           } catch (IllegalArgumentException ignored) {
               // Keep a malformed legacy run id from breaking a best-time query.
           }
       }
       return new OfficialTime(officialTicks, displayMillis, source, runId);
   }

   /* =======================================================
      DRS REGIONS
======================================================= */
    void ensureTrackContributorsColumn(Connection conn) throws SQLException {
        try (
            PreparedStatement ps = conn.prepareStatement("PRAGMA table_info(fr_tracks)");
            ResultSet rs = ps.executeQuery()
        ) {
            while (rs.next()) {
                if ("contributors".equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN contributors TEXT DEFAULT ''");
        }
    }

    void ensureTrackTagsColumn(Connection conn) throws SQLException {
        try (
            PreparedStatement ps = conn.prepareStatement("PRAGMA table_info(fr_tracks)");
            ResultSet rs = ps.executeQuery()
        ) {
            while (rs.next()) {
                if ("TAGS".equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN TAGS TEXT DEFAULT ''");
        }
    }

    void ensureTrackMinVersionColumn(Connection conn) throws SQLException {
        try (
            PreparedStatement ps = conn.prepareStatement("PRAGMA table_info(fr_tracks)");
            ResultSet rs = ps.executeQuery()
        ) {
            while (rs.next()) {
                if ("minVersion".equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN minVersion TEXT DEFAULT NULL");
        }
    }

    void ensureTrackGridsPerRowColumn(Connection conn) throws SQLException {
        try (
            PreparedStatement ps = conn.prepareStatement("PRAGMA table_info(fr_tracks)");
            ResultSet rs = ps.executeQuery()
        ) {
            while (rs.next()) {
                if ("gridsPerRow".equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN gridsPerRow INTEGER DEFAULT 0");
        }
    }

    void ensureTrackDifficultyColumn(Connection conn) throws SQLException {
        try (
            PreparedStatement ps = conn.prepareStatement("PRAGMA table_info(fr_tracks)");
            ResultSet rs = ps.executeQuery()
        ) {
            while (rs.next()) {
                if ("DIFFICULTY".equalsIgnoreCase(rs.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("ALTER TABLE fr_tracks ADD COLUMN DIFFICULTY TEXT DEFAULT ''");
        }
    }

    public static int compareOfficialTimes(OfficialTime left, OfficialTime right) {
        if (left == right) return 0;
        if (left == null) return -1;
        if (right == null) return 1;
        int ticks = Integer.compare(left.officialTicks(), right.officialTicks());
        if (ticks != 0) return ticks;
        return Integer.compare(left.displayMillis(), right.displayMillis());
    }

    public static class TrackIconData {
        private final String materialName;
        private final int amount;
        private final String meta;

        public TrackIconData(String materialName, int amount, String meta) {
            this.materialName = materialName;
            this.amount = amount;
            this.meta = meta;
        }

        public String getMaterialName() { return materialName; }
        public int getAmount() { return amount; }
        public String getMeta() { return meta; }

        /**
         * Builds the ItemStack for this track icon, applying material, amount
         * and the parsed meta (e.g. level=2, custom_model_data=42).
         */
        public ItemStack toItemStack() {
            return toItemStack(null, null);
        }

        /**
         * Builds the icon and applies the given display name/lore on the same
         * {@link ItemMeta} as the block-state props (e.g. LIGHT level). Setting the
         * block state resets item deviations on 1.20.5+, so the name/lore must be set
         * after it — doing everything in one pass avoids losing the level on a later
         * getItemMeta()/setItemMeta() round-trip.
         *
         * <p>Brackets are parsed with the same syntax vanilla {@code /give} accepts
         * (see {@link ItemComponentParser}), so any data component or block state
         * property the item supports works here.
         *
         * <p>A stored meta that the server no longer accepts (icon configured before
         * an update, or a component that changed) degrades to the plain material
         * instead of propagating an exception: one broken track must not take down
         * the whole menu. {@code /te icon} rejects bad input up front, so this only
         * covers data that was already saved.
         */
        public ItemStack toItemStack(String displayName, java.util.List<String> lore) {
            Material mat;
            try {
                mat = Material.valueOf(materialName.toUpperCase());
            } catch (Exception e) {
                mat = Material.PAPER;
            }
            try {
                return ItemComponentParser.build(mat, amount, meta, displayName, lore);
            } catch (ItemComponentParser.ParseException | LinkageError e) {
                // LinkageError covers NoSuchMethodError from a mismatched Gson/API
                // signature: catching it here keeps one bad icon from taking down the
                // whole menu (an Error would otherwise escape and break the task).
                ItemStack fallback = new ItemStack(mat, Math.max(1, amount));
                if (displayName != null || lore != null) {
                    ItemMeta fallbackMeta = fallback.getItemMeta();
                    if (fallbackMeta != null) {
                        if (displayName != null) {
                            fallbackMeta.setDisplayName(displayName);
                        }
                        if (lore != null) {
                            fallbackMeta.setLore(lore);
                        }
                        fallback.setItemMeta(fallbackMeta);
                    }
                }
                return fallback;
            }
        }
    }

    public DatabaseType getDatabaseType() {
        return this.databaseType;
    }

    /**
     * Migration: adds bedrock_world, bedrock_x, bedrock_y, bedrock_z columns
     * to fr_holograms table if they don't exist (for older databases).
     */
    private static void migrateHologramTable(Statement stmt) {
        String[] bedrockColumns = {"bedrock_world", "bedrock_x", "bedrock_y", "bedrock_z"};
        for (String col : bedrockColumns) {
            try {
                stmt.executeUpdate("ALTER TABLE fr_holograms ADD COLUMN " + col + (col.equals("bedrock_world") ? " TEXT" : " REAL"));
            } catch (SQLException ignored) {
                // Column already exists – ignore
            }
        }
    }

    void handleSqlError(SQLException e) {
        // 1. Detailed log to console
        String message = e.getMessage();
        plugin
            .getLogger()
            .log(Level.SEVERE, "[FormulaRacing] Erro SQL detectado!", e);

        // 2. Robust dead connection check
        // SQLState starting with "08" generally indicates a connection/communication error
        String sqlState = e.getSQLState();
        boolean connectionIssue = false;

        if (sqlState != null && sqlState.startsWith("08")) {
            connectionIssue = true;
        } else if (message != null) {
            String lower = message.toLowerCase(Locale.ROOT);
            if (
                lower.contains("closed") ||
                lower.contains("broken pipe") ||
                lower.contains("communication link failure")
            ) {
                connectionIssue = true;
            }
        }

        // 3. Reset the connection if needed
        if (connectionIssue) {
            plugin
                .getLogger()
                .warning(
                    "[FormulaRacing] Conexão com o banco perdida. Tentando resetar..."
                );
            try {
                if (this.connection != null && !this.connection.isClosed()) {
                    this.connection.close();
                }
            } catch (SQLException ignored) {
                // Ignore error when closing an already dead connection
            }
            this.connection = null; // Forces getOrConnect to create a new one on the next call
        }
    }

    public synchronized void closePool() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "[FormulaRacing] Erro ao fechar conexão com o banco de dados", e);
        }
    }

    // ======================== INNER CLASSES ========================

    public class PlayerTime {

        private final UUID playerUUID;
        private final String playerName;
        private final double time;
        private final int checkpointsReached;
        private final int totalCheckpoints;
        private final boolean finished; // now explicit

        public PlayerTime(
            UUID playerUUID,
            String playerName,
            double time,
            int checkpointsReached,
            int totalCheckpoints,
            boolean finished
        ) {
            this.playerUUID = playerUUID;
            this.playerName = playerName;
            this.time = time;
            this.checkpointsReached = checkpointsReached;
            this.totalCheckpoints = totalCheckpoints;
            this.finished = finished;
        }

        public UUID getPlayerUUID() {
            return playerUUID;
        }

        public String getPlayerName() {
            return playerName;
        }

        public double getTime() {
            return this.time;
        }

        public int getCheckpointsReached() {
            return checkpointsReached;
        }

        public int getTotalCheckpoints() {
            return totalCheckpoints;
        }

        public boolean isFinished() {
            return finished || checkpointsReached >= totalCheckpoints;
        } // automatic fallback
    }

    /* ========================================================
     *  GIMMICKS
     *  Definition per track (fr_gimmicks) + schedule per heat
     *  (fr_heat_gimmicks, see HeatGimmickRow).
     * ======================================================== */

    /* ========================================================
     *  GIMMICKS (legado, file-only agora — ver GimmickStore)
     *  As tabelas continuam sendo criadas para compatibilidade,
     *  mas o GimmickManager não usa mais o banco.
     * ======================================================== */

    public static class HeatGimmickRow {

        private final int id;
        private final int heatId;
        private final int gimmickId;
        private final int triggerLap;

        public HeatGimmickRow(int id, int heatId, int gimmickId, int triggerLap) {
            this.id = id;
            this.heatId = heatId;
            this.gimmickId = gimmickId;
            this.triggerLap = triggerLap;
        }

        public int getId() {
            return id;
        }

        public int getHeatId() {
            return heatId;
        }

        public int getGimmickId() {
            return gimmickId;
        }

        public int getTriggerLap() {
            return triggerLap;
        }
    }

    public static class TrackData {

        // --- Main track fields ---
        private final String trackName; // ORIGINAL track name (with formatting)
        private final Location spawnLocation; // Configured spawn location
        private final String worldName; // Name of the world where the track is
        private final String ownerName; // Creator/owner name
        private final String iconName; // Icon name (Material) used in menu
        private final int totalCheckpoints; // Total number of track checkpoints
        private final Long gameTime; // Fixed day time (ticks), null = use server default
        private final boolean open; // Whether the track is open for racing
        private final String minVersion;

        // --- Constructor ---
        public TrackData(
            String trackName,
            Location spawnLocation,
            String worldName,
            String ownerName,
            String iconName,
            int totalCheckpoints,
            Long gameTime,
            boolean open,
            String minVersion
        ) {
            this.trackName = trackName;
            this.spawnLocation = spawnLocation;
            this.worldName = worldName;
            this.ownerName = ownerName;
            this.iconName = iconName;
            this.totalCheckpoints = totalCheckpoints;
            this.gameTime = gameTime;
            this.open = open;
            this.minVersion = minVersion;
        }

        public TrackData(
            String trackName,
            Location spawnLocation,
            String worldName,
            String ownerName,
            String iconName,
            int totalCheckpoints,
            Long gameTime,
            boolean open
        ) {
            this(
                trackName,
                spawnLocation,
                worldName,
                ownerName,
                iconName,
                totalCheckpoints,
                gameTime,
                open,
                null
            );
        }

        // --- Getters ---
        public String getTrackName() {
            return trackName;
        }

        public Location getSpawnLocation() {
            return spawnLocation;
        }

        public String getWorldName() {
            return worldName;
        }

        public String getOwnerName() {
            return ownerName;
        }

        public String getIconName() {
            return iconName;
        }

        public int getTotalCheckpoints() {
            return totalCheckpoints;
        }

        public Long getGameTime() {
            return gameTime;
        }

        public boolean isOpen() {
            return open;
        }

        public String getMinVersion() {
            return minVersion;
        }
    }

    public static class RegionData {

        private final int id;
        private final String trackName; // Display Name (with spaces)
        private final String trackNameWS; // Internal Name (without spaces)
        private final String type; // START, END, etc.
        private final String world;
        private final String shape; // AABB or POLY
        private final String points; // For POLY: "x1,z1;x2,z2;x3,z3..."
        private final double minX, minY, minZ;
        private final double maxX, maxY, maxZ;

        public RegionData(
            int id,
            String trackName,
            String trackNameWS,
            String type,
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            String world
        ) {
            this(
                id,
                trackName,
                trackNameWS,
                type,
                "AABB",
                null,
                minX,
                minY,
                minZ,
                maxX,
                maxY,
                maxZ,
                world
            );
        }

        public RegionData(
            int id,
            String trackName,
            String trackNameWS,
            String type,
            String shape,
            String points,
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ,
            String world
        ) {
            this.id = id;
            this.trackName = trackName;
            this.trackNameWS = trackNameWS;
            this.type = type.toUpperCase();
            this.shape = shape != null ? shape.toUpperCase() : "AABB";
            this.points = points;
            this.minX = Math.min(minX, maxX);
            this.minY = Math.min(minY, maxY);
            this.minZ = Math.min(minZ, maxZ);
            this.maxX = Math.max(minX, maxX);
            this.maxY = Math.max(minY, maxY);
            this.maxZ = Math.max(minZ, maxZ);
            this.world = world;
        }

        public int getId() {
            return id;
        }

        public String getTrackName() {
            return trackName;
        }

        public String getTrackNameWS() {
            return trackNameWS;
        }

        public String getType() {
            return type;
        }

        public String getWorld() {
            return world;
        }

        public String getShape() {
            return shape;
        }

        public boolean isPoly() {
            return "POLY".equals(shape);
        }

        public String getPoints() {
            return points;
        }

        public double[][] getPolyPoints() {
            if (points == null || points.isEmpty()) {
                return new double[0][];
            }
            String[] pairs = points.split(";");
            java.util.List<double[]> parsed = new java.util.ArrayList<>();
            for (String pair : pairs) {
                String[] coords = pair.split(",");
                try {
                    if (coords.length == 2) {
                        // "x,z" — canonical stored form.
                        parsed.add(new double[] {
                            Double.parseDouble(coords[0].trim()),
                            Double.parseDouble(coords[1].trim()),
                        });
                    } else if (coords.length >= 3) {
                        // Legacy form written by WorldEditSelect.getPointsString:
                        // "x,y,z". The polygon test is 2D (XZ), so Y is dropped.
                        parsed.add(new double[] {
                            Double.parseDouble(coords[0].trim()),
                            Double.parseDouble(coords[2].trim()),
                        });
                    }
                } catch (NumberFormatException ignored) {
                    // skip malformed point
                }
            }
            return parsed.toArray(new double[0][]);
        }

        public double getMinX() {
            return minX;
        }

        public double getMinY() {
            return minY;
        }

        public double getMinZ() {
            return minZ;
        }

        public double getMaxX() {
            return maxX;
        }

        public double getMaxY() {
            return maxY;
        }

        public double getMaxZ() {
            return maxZ;
        }
    }

    public static class TrackRecord {

        private final String playerName;
        private final double time;
        private final int checkpointsReached;
        private final boolean finished;
        private final long timeCreated;
        private final OfficialTime officialTime;

        public TrackRecord(
            String playerName,
            double time,
            int checkpointsReached,
            boolean finished,
            long timeCreated
        ) {
            this(playerName, time, checkpointsReached, finished, timeCreated, null);
        }

        public TrackRecord(
            String playerName,
            double time,
            int checkpointsReached,
            boolean finished,
            long timeCreated,
            OfficialTime officialTime
        ) {
            this.playerName = playerName;
            this.time = time;
            this.checkpointsReached = checkpointsReached;
            this.finished = finished;
            this.timeCreated = timeCreated;
            this.officialTime = officialTime;
        }

        public String getPlayerName() {
            return playerName;
        }

        public double getTime() {
            return time;
        }

        public OfficialTime getOfficialTime() {
            return officialTime;
        }

        public int getCheckpointsReached() {
            return checkpointsReached;
        }

        public boolean isFinished() {
            return finished;
        }

        public long getTimeCreated() {
            return timeCreated;
        }
    }

    public class BoatUtilsVanillaValues {

        public static final float STEP_HEIGHT = 0f;
        public static final float DEFAULT_SLIPPERINESS = 0.6f;
        public static final boolean FALL_DAMAGE = true;
        public static final boolean WATER_ELEVATION = false;
        public static final boolean AIR_CONTROL = false;
        public static final float JUMP_FORCE = 0f;
        public static final double GRAVITY = -0.03999999910593033;
        public static final float YAW_ACCEL = 1.0f;
        public static final float FORWARD_ACCEL = 0.04f;
        public static final float BACKWARD_ACCEL = 0.005f;
        public static final float TURN_FORWARD_ACCEL = 0.005f;
        public static final boolean ALLOW_ACCEL_STACKING = true;
        public static final boolean UNDERWATER_CONTROL = false;
        public static final boolean SURFACE_WATER_CONTROL = false;
        public static final int COYOTE_TIME = 0;
        public static final boolean WATER_JUMPING = false;
        public static final float SWIM_FORCE = 0f;
        public static final int COLLISION_MODE = 0;
        public static final boolean AIR_STEPPING = false;
        public static final boolean TEN_STEP_INTERPOLATION = false;
        public static final int COLLISION_RESOLUTION = 5;

        public static final String CUSTOM_SLIPPERINESS = null;
        public static final String PER_BLOCK_SETTING = null;

        public static final float WALLTAP_MULTIPLIER = 0f;
        public static final int JUMPS = 1;
        public static final float SCALE = 1f;
        public static final float STEP_UP_SLIPPERINESS = 1f;
        public static final boolean FIX_DOUBLE_WATER_ELEVATION = false;
        public static final float LATERAL_SLIPPERINESS = 1f;
        public static final float BRAKE_SLIPPERINESS = 1f;
        public static final boolean MULTI_STEPPING = false;
        public static final float MAX_SPEED = -1f;
        public static final float MAX_SPEED_RESISTANCE = 0f;
        public static final boolean HONEY_COMPATIBILITY = false;
        public static final String COLLISION_FILTER = null;
    }

    /**
     * Classe para armazenar dados de pit stop region (entrada, saída e AREA de minigame)
     */
    public class PitStopData {

        private final String trackName;
        private final Location entryMin, entryMax;
        private final Location exitMin, exitMax;
        private final Location areaMin, areaMax;
        // NEW FIELDS
        private final Location startMin, startMax;

        public PitStopData(
            String trackName,
            Location entryMin,
            Location entryMax,
            Location exitMin,
            Location exitMax,
            Location areaMin,
            Location areaMax,
            Location startMin,
            Location startMax
        ) {
            this.trackName = trackName;
            this.entryMin = entryMin;
            this.entryMax = entryMax;
            this.exitMin = exitMin;
            this.exitMax = exitMax;
            this.areaMin = areaMin;
            this.areaMax = areaMax;
            this.startMin = startMin;
            this.startMax = startMax;
        }

        // Don't forget to add Getters for startMin and startMax down here
        public Location getStartMin() {
            return startMin;
        }

        public Location getStartMax() {
            return startMax;
        }

        public String getTrackNameWS() {
            return trackName;
        }

        public Location getEntryMin() {
            return entryMin;
        }

        public Location getEntryMax() {
            return entryMax;
        }

        public Location getExitMin() {
            return exitMin;
        }

        public Location getExitMax() {
            return exitMax;
        }

        public Location getAreaMin() {
            return areaMin;
        }

        public Location getAreaMax() {
            return areaMax;
        }
    }

    /**
     * Salva pit stop entry region para uma pista
     */
    
    /* ==================== Repository Facade Delegates ==================== */

    // ---- DrsRepository ----
    public boolean saveDrsZone(
            String trackName,
            String type, // "detect", "drs", "end"
            Location min,
            Location max
    )
    {
        return drsRepository.saveDrsZone(trackName, type, min, max);
    }

    public boolean clearAllDrsRegions(String trackName)
    {
        return drsRepository.clearAllDrsRegions(trackName);
    }

    public synchronized boolean deleteDRSRegionByID(int id)
    {
        return drsRepository.deleteDRSRegionByID(id);
    }

    // ---- PlayerRepository ----
    String resolvePlatform(UUID playerUUID, String playerName)
    {
        return playerRepository.resolvePlatform(playerUUID, playerName);
    }

    public synchronized String getPlayerLanguage(UUID uuid)
    {
        return playerRepository.getPlayerLanguage(uuid);
    }

    public synchronized void setPlayerLanguage(UUID uuid, String lang)
    {
        playerRepository.setPlayerLanguage(uuid, lang);
    }

    public synchronized String getPlayerColor1(UUID uuid)
    {
        return playerRepository.getPlayerColor1(uuid);
    }

    public synchronized void setPlayerColor1(UUID uuid, String hex)
    {
        playerRepository.setPlayerColor1(uuid, hex);
    }

    public synchronized String getPlayerColor2(UUID uuid)
    {
        return playerRepository.getPlayerColor2(uuid);
    }

    public synchronized void migrateNullPlayerColors()
    {
        playerRepository.migrateNullPlayerColors();
    }

    public synchronized void setPlayerColor2(UUID uuid, String hex)
    {
        playerRepository.setPlayerColor2(uuid, hex);
    }

    public synchronized void setPlayerBoatType(UUID uuid, int boatId)
    {
        playerRepository.setPlayerBoatType(uuid, boatId);
    }

    public synchronized boolean playerExists(UUID uuid)
    {
        return playerRepository.playerExists(uuid);
    }

    public synchronized void setSelectedHeat(UUID uuid, Integer heatId)
    {
        playerRepository.setSelectedHeat(uuid, heatId);
    }

    public synchronized Optional<Integer> getPlayerSelectedHeat(UUID uuid)
    {
        return playerRepository.getPlayerSelectedHeat(uuid);
    }

    public synchronized int getPlayerBoatType(UUID playerUUID)
    {
        return playerRepository.getPlayerBoatType(playerUUID);
    }

    public boolean getTimeTrialScoreboard(UUID playerUUID)
    {
        return playerRepository.getTimeTrialScoreboard(playerUUID);
    }

    public synchronized boolean setTimeTrialScoreboard(
        UUID playerUUID,
        boolean value
    )
    {
        return playerRepository.setTimeTrialScoreboard(playerUUID, value);
    }

    public synchronized boolean insertPlayer(UUID uuid, String displayName)
    {
        return playerRepository.insertPlayer(uuid, displayName);
    }

    public synchronized UUID getPlayerUUIDByName(String playerName)
    {
        return playerRepository.getPlayerUUIDByName(playerName);
    }

    public synchronized boolean getTimeTrialEnabled(UUID playerUUID)
    {
        return playerRepository.getTimeTrialEnabled(playerUUID);
    }

    public synchronized void suspendTimeTrialFlag(UUID playerUUID)
    {
        playerRepository.suspendTimeTrialFlag(playerUUID);
    }

    public synchronized void restoreTimeTrialFlag(UUID playerUUID)
    {
        playerRepository.restoreTimeTrialFlag(playerUUID);
    }

    public synchronized boolean isTimeTrialFlagSuspended(UUID playerUUID)
    {
        return playerRepository.isTimeTrialFlagSuspended(playerUUID);
    }

    public synchronized void setTimeTrialEnabled(
        UUID playerUUID,
        boolean enabled
    )
    {
        playerRepository.setTimeTrialEnabled(playerUUID, enabled);
    }

    public synchronized boolean getPlayerCompactMode(UUID uuid)
    {
        return playerRepository.getPlayerCompactMode(uuid);
    }

    public synchronized void setPlayerCompactMode(UUID uuid, boolean compact)
    {
        playerRepository.setPlayerCompactMode(uuid, compact);
    }

    public synchronized boolean getRaceProgressBar(UUID uuid)
    {
        return playerRepository.getRaceProgressBar(uuid);
    }

    public synchronized void setRaceProgressBar(UUID uuid, boolean value)
    {
        playerRepository.setRaceProgressBar(uuid, value);
    }

    public void clearPlayerCaches(UUID playerUUID)
    {
        playerRepository.clearPlayerCaches(playerUUID);
    }

    public synchronized void setLonelyModePlayer(
        UUID uuid,
        boolean lonelyMode
    )
    {
        playerRepository.setLonelyModePlayer(uuid, lonelyMode);
    }

    public synchronized boolean getLonelyModePlayer(UUID uuid)
    {
        return playerRepository.getLonelyModePlayer(uuid);
    }

    public synchronized void setSelectedEvent(UUID uuid, String eventName)
    {
        playerRepository.setSelectedEvent(uuid, eventName);
    }

    public synchronized Optional<
        dev.EfraGroup.formulaRacing.Event.Events
    > getPlayerSelectedEvent(UUID playerUUID)
    {
        return playerRepository.getPlayerSelectedEvent(playerUUID);
    }

    public synchronized void setPlayerSelectedEvent(
        UUID playerUUID,
        dev.EfraGroup.formulaRacing.Event.Events event
    )
    {
        playerRepository.setPlayerSelectedEvent(playerUUID, event);
    }

    public synchronized void clearPlayerSelectedEvent(UUID playerUUID)
    {
        playerRepository.clearPlayerSelectedEvent(playerUUID);
    }

    public synchronized void clearAllPlayerSelectedEvents()
    {
        playerRepository.clearAllPlayerSelectedEvents();
    }

    // ---- PartyRepository ----
    public synchronized void deleteAllParties() throws SQLException
    {
        partyRepository.deleteAllParties();
    }

    public synchronized boolean hasParty(UUID uuid) throws SQLException
    {
        return partyRepository.hasParty(uuid);
    }

    public synchronized boolean createParty(UUID owner) throws SQLException
    {
        return partyRepository.createParty(owner);
    }

    public synchronized UUID getOwner(UUID member) throws SQLException
    {
        return partyRepository.getOwner(member);
    }

    public synchronized String getMembers(UUID owner) throws SQLException
    {
        return partyRepository.getMembers(owner);
    }

    public synchronized void addMember(UUID owner, UUID member)
        throws SQLException
    {
        partyRepository.addMember(owner, member);
    }

    public synchronized void removeMember(UUID owner, UUID member)
        throws SQLException
    {
        partyRepository.removeMember(owner, member);
    }

    public synchronized void disbandParty(UUID owner) throws SQLException
    {
        partyRepository.disbandParty(owner);
    }

    // ---- CheckpointRepository ----
    public synchronized List<Integer> getCheckpointIds(String trackNameWS)
    {
        return checkpointRepository.getCheckpointIds(trackNameWS);
    }

    public List<RegionData> getCheckpoints(String trackNameWS)
    {
        return checkpointRepository.getCheckpoints(trackNameWS);
    }

    public synchronized void clearCheckpointsCache(String trackNameWS)
    {
        checkpointRepository.clearCheckpointsCache(trackNameWS);
    }

    public int getCheckpointCount(String trackNameWS)
    {
        return checkpointRepository.getCheckpointCount(trackNameWS);
    }

    public void clearCheckpointCountCache(String trackNameWS)
    {
        checkpointRepository.clearCheckpointCountCache(trackNameWS);
    }

    public synchronized boolean addCheckpoint(
        int checkpointId,
        String trackNameWS,
        Player player
    )
    {
        return checkpointRepository.addCheckpoint(checkpointId, trackNameWS, player);
    }

    public synchronized boolean addCheckpointPoly(
        int checkpointId,
        String trackNameWS,
        Player player,
        String points
    )
    {
        return checkpointRepository.addCheckpointPoly(checkpointId, trackNameWS, player, points);
    }

    public synchronized List<RegionData> getAllRegions()
    {
        return checkpointRepository.getAllRegions();
    }

    public synchronized List<double[]> getItemBoxes(String trackName)
    {
        return checkpointRepository.getItemBoxes(trackName);
    }

    public boolean isCircuit(String trackNameWS)
    {
        return checkpointRepository.isCircuit(trackNameWS);
    }

    public synchronized boolean deleteRegionById(int regionId)
    {
        return checkpointRepository.deleteRegionById(regionId);
    }

    String getTrackNameWSForRegion(int regionId)
    {
        return checkpointRepository.getTrackNameWSForRegion(regionId);
    }

    String getTrackNameWSForCheckpoint(int checkpointRowId)
    {
        return checkpointRepository.getTrackNameWSForCheckpoint(checkpointRowId);
    }

    public synchronized boolean removeCheckpoint(
        String trackName,
        int checkpointId
    )
    {
        return checkpointRepository.removeCheckpoint(trackName, checkpointId);
    }

    public synchronized boolean removeCheckpointById(int id)
    {
        return checkpointRepository.removeCheckpointById(id);
    }

    public synchronized boolean updateRegionBounds(
        int regionId,
        double minX,
        double minY,
        double minZ,
        double maxX,
        double maxY,
        double maxZ
    )
    {
        return checkpointRepository.updateRegionBounds(regionId, minX, minY, minZ, maxX, maxY, maxZ);
    }

    public synchronized int saveRegion(
        String track,
        Location min,
        Location max,
        String type
    )
    {
        return checkpointRepository.saveRegion(track, min, max, type);
    }

    public synchronized int saveRegion(
        String track,
        Location min,
        Location max,
        String type,
        String shape,
        List<Location> points
    )
    {
        return checkpointRepository.saveRegion(track, min, max, type, shape, points);
    }

    public synchronized void cleanOrphanedCheckpoints()
    {
        checkpointRepository.cleanOrphanedCheckpoints();
    }

    // ---- TrackRepository ----
    public synchronized void normalizeAllTrackNames()
    {
        trackRepository.normalizeAllTrackNames();
    }

    int normalizeTrackColumn(
            Connection conn,
            String table,
            String column,
            Map<String, String> mapping,
            String label)
    {
        return trackRepository.normalizeTrackColumn(conn, table, column, mapping, label);
    }

    public String getTrackNameFromDuelId(int duelId)
    {
        return trackRepository.getTrackNameFromDuelId(duelId);
    }

    public synchronized boolean renameTrack(String oldName, String newName)
    {
        return trackRepository.renameTrack(oldName, newName);
    }

    void dedupeTrackCaseVariants(Connection conn, String trackNameWS)
    {
        trackRepository.dedupeTrackCaseVariants(conn, trackNameWS);
    }

    void dedupeAndNormaliseTable(
            Connection conn, String table, String[] otherKeyColumns, String trackNameWS)
    {
        trackRepository.dedupeAndNormaliseTable(conn, table, otherKeyColumns, trackNameWS);
    }

    void logRenameFix(String table, String what, int affected)
    {
        trackRepository.logRenameFix(table, what, affected);
    }

    void logRenameSkip(String table, SQLException e)
    {
        trackRepository.logRenameSkip(table, e);
    }

    public synchronized boolean createTrack(
        String trackName,
        Location spawnLocation,
        String ownerName,
        String ownerUuid
    )
    {
        return trackRepository.createTrack(trackName, spawnLocation, ownerName, ownerUuid);
    }

    public synchronized Location deleteTrack(String trackName)
    {
        return trackRepository.deleteTrack(trackName);
    }

    public synchronized java.util.Set<String> getTracksPlayedByPlayer(UUID playerUUID)
    {
        return trackRepository.getTracksPlayedByPlayer(playerUUID);
    }

    public synchronized List<String> getAllTracks()
    {
        return trackRepository.getAllTracks();
    }

    public synchronized boolean setTrackTags(String trackName, List<String> tags)
    {
        return trackRepository.setTrackTags(trackName, tags);
    }

    public synchronized List<String> getTrackTags(String trackName)
    {
        return trackRepository.getTrackTags(trackName);
    }

    public synchronized Map<String, List<String>> getAllTrackTags()
    {
        return trackRepository.getAllTrackTags();
    }

    public synchronized boolean addTrackTag(String trackName, String tag)
    {
        return trackRepository.addTrackTag(trackName, tag);
    }

    public synchronized boolean removeTrackTag(String trackName, String tag)
    {
        return trackRepository.removeTrackTag(trackName, tag);
    }

    public synchronized boolean resetTrackTags(String trackName)
    {
        return trackRepository.resetTrackTags(trackName);
    }

    public synchronized List<String> getTrackContributors(String trackName)
    {
        return trackRepository.getTrackContributors(trackName);
    }

    public synchronized boolean setTrackContributors(String trackName, List<String> contributors)
    {
        return trackRepository.setTrackContributors(trackName, contributors);
    }

    public synchronized boolean addTrackContributor(String trackName, String uuid)
    {
        return trackRepository.addTrackContributor(trackName, uuid);
    }

    public synchronized boolean removeTrackContributor(String trackName, String uuid)
    {
        return trackRepository.removeTrackContributor(trackName, uuid);
    }

    public synchronized boolean resetTrackContributors(String trackName)
    {
        return trackRepository.resetTrackContributors(trackName);
    }

    public synchronized boolean setTrackMinVersion(String trackName, String minVersion)
    {
        return trackRepository.setTrackMinVersion(trackName, minVersion);
    }

    public synchronized String getTrackMinVersion(String trackName)
    {
        return trackRepository.getTrackMinVersion(trackName);
    }

    public synchronized boolean setTrackGridsPerRow(String trackName, int gridsPerRow)
    {
        return trackRepository.setTrackGridsPerRow(trackName, gridsPerRow);
    }

    public synchronized int getTrackGridsPerRow(String trackName)
    {
        return trackRepository.getTrackGridsPerRow(trackName);
    }

    public synchronized boolean setTrackDifficulty(String trackName, String difficulty)
    {
        return trackRepository.setTrackDifficulty(trackName, difficulty);
    }

    public synchronized String getTrackDifficulty(String trackName)
    {
        return trackRepository.getTrackDifficulty(trackName);
    }

    public synchronized Map<String, String> getAllTrackDifficulties()
    {
        return trackRepository.getAllTrackDifficulties();
    }

    public synchronized Map<String, TrackIconData> getAllTrackIconData()
    {
        return trackRepository.getAllTrackIconData();
    }

    public synchronized Map<String, Integer> getAllTrackTimeCounts()
    {
        return trackRepository.getAllTrackTimeCounts();
    }

    public synchronized boolean isTrackExists(String trackName)
    {
        return trackRepository.isTrackExists(trackName);
    }

    public synchronized Double getTrackRecord(String trackName)
    {
        return trackRepository.getTrackRecord(trackName);
    }

    public synchronized Map<String, String> getTrackRankTimes(String trackName)
    {
        return trackRepository.getTrackRankTimes(trackName);
    }

    public synchronized boolean setTrackIcon(
        String trackName,
        String iconName
    )
    {
        return trackRepository.setTrackIcon(trackName, iconName);
    }

    public synchronized boolean setTrackIcon(
        String trackName,
        String iconName,
        int amount,
        String iconMeta
    )
    {
        return trackRepository.setTrackIcon(trackName, iconName, amount, iconMeta);
    }

    public synchronized boolean setTrackSpawn(
        String trackName,
        Location location
    )
    {
        return trackRepository.setTrackSpawn(trackName, location);
    }

    public synchronized String getTrackOwner(String trackNameWS)
    {
        return trackRepository.getTrackOwner(trackNameWS);
    }

    public synchronized boolean setTrackOwner(
        String trackNameWS,
        String newOwnerName
    )
    {
        return trackRepository.setTrackOwner(trackNameWS, newOwnerName);
    }

    public synchronized Map<String, TrackData> getAllTracksWithData()
    {
        return trackRepository.getAllTracksWithData();
    }

    public synchronized int getOpenTracksCount()
    {
        return trackRepository.getOpenTracksCount();
    }

    public synchronized void setTrackOpen(String trackName, boolean open)
    {
        trackRepository.setTrackOpen(trackName, open);
    }

    public synchronized Set<String> getOpenTracks()
    {
        return trackRepository.getOpenTracks();
    }

    public synchronized List<String> getAllTrackNames()
    {
        return trackRepository.getAllTrackNames();
    }

    public synchronized boolean isTrackOpen(String trackName)
    {
        return trackRepository.isTrackOpen(trackName);
    }

    public synchronized TrackData getTrackData(String trackName)
    {
        return trackRepository.getTrackData(trackName);
    }

    public synchronized Location getTrackSpawn(String trackName)
    {
        return trackRepository.getTrackSpawn(trackName);
    }

    public synchronized long getTrackGameTime(String trackName)
    {
        return trackRepository.getTrackGameTime(trackName);
    }

    public synchronized boolean setTrackGameTime(String trackName, long gameTime)
    {
        return trackRepository.setTrackGameTime(trackName, gameTime);
    }

    public synchronized boolean saveHologramLocation(
        String trackName,
        Location location
    )
    {
        return trackRepository.saveHologramLocation(trackName, location);
    }

    public synchronized boolean saveHologramLocation(
        String trackName,
        String type,
        Location location
    )
    {
        return trackRepository.saveHologramLocation(trackName, type, location);
    }

    public synchronized TrackIconData getTrackIconData(String trackName)
    {
        return trackRepository.getTrackIconData(trackName);
    }

    public synchronized Location getHologramLocation(String trackName)
    {
        return trackRepository.getHologramLocation(trackName);
    }

    public synchronized Location getHologramLocation(String trackName, String type)
    {
        return trackRepository.getHologramLocation(trackName, type);
    }

    public synchronized boolean isHologramEnabled(String trackName, String type)
    {
        return trackRepository.isHologramEnabled(trackName, type);
    }

    public synchronized void setHologramEnabled(String trackName, String type, boolean enabled)
    {
        trackRepository.setHologramEnabled(trackName, type, enabled);
    }

    public void setTrackFinishAll(String trackNameWS, Location loc)
    {
        trackRepository.setTrackFinishAll(trackNameWS, loc);
    }

    public Location getTrackFinishAll(String trackNameWS)
    {
        return trackRepository.getTrackFinishAll(trackNameWS);
    }

    public void setTrackFinishPos(
        String trackNameWS,
        int position,
        Location loc
    )
    {
        trackRepository.setTrackFinishPos(trackNameWS, position, loc);
    }

    public Location getTrackFinishPos(String trackNameWS, int position)
    {
        return trackRepository.getTrackFinishPos(trackNameWS, position);
    }

    TrackData createTrackDataFromResultSet(
        ResultSet rs,
        String trackNameWSQuery
    ) throws SQLException
    {
        return trackRepository.createTrackDataFromResultSet(rs, trackNameWSQuery);
    }

    boolean getOpenFromResultSet(ResultSet rs)
    {
        return trackRepository.getOpenFromResultSet(rs);
    }

    Long getGameTimeFromResultSet(ResultSet rs) throws SQLException
    {
        return trackRepository.getGameTimeFromResultSet(rs);
    }

    public synchronized int getTrackMinObuVersion(String trackNameWS)
    {
        return trackRepository.getTrackMinObuVersion(trackNameWS);
    }

    public synchronized boolean checkPlayerObuVersion(UUID playerUUID, String trackNameWS)
    {
        return trackRepository.checkPlayerObuVersion(playerUUID, trackNameWS);
    }

    public synchronized boolean checkPlayerMcVersion(Player player, String trackNameWS)
    {
        return trackRepository.checkPlayerMcVersion(player, trackNameWS);
    }

    public synchronized boolean checkMcVersion(int currentProtocol, String trackNameWS)
    {
        return trackRepository.checkMcVersion(currentProtocol, trackNameWS);
    }

    // ---- GridCameraRepository ----
    public synchronized boolean addGridPosition(
        String trackName,
        int gridId,
        Location location
    )
    {
        return gridCameraRepository.addGridPosition(trackName, gridId, location);
    }

    public synchronized boolean removeGridPosition(
        String trackName,
        int gridNumber
    )
    {
        return gridCameraRepository.removeGridPosition(trackName, gridNumber);
    }

    public synchronized List<GridPosition> getGridPositions(String trackName)
    {
        return gridCameraRepository.getGridPositions(trackName);
    }

    public synchronized boolean clearGridPositions(String trackName)
    {
        return gridCameraRepository.clearGridPositions(trackName);
    }

    public synchronized boolean addQualiGridPosition(
        String trackName,
        int id,
        Location location
    )
    {
        return gridCameraRepository.addQualiGridPosition(trackName, id, location);
    }

    public synchronized boolean removeQualiGridPosition(
        String trackName,
        int id
    )
    {
        return gridCameraRepository.removeQualiGridPosition(trackName, id);
    }

    public synchronized List<GridPosition> getQualiGridPositions(String trackName)
    {
        return gridCameraRepository.getQualiGridPositions(trackName);
    }

    public synchronized boolean clearQualiGridPositions(String trackName)
    {
        return gridCameraRepository.clearQualiGridPositions(trackName);
    }

    public synchronized List<Integer> getCamerasForTrack(String trackName)
    {
        return gridCameraRepository.getCamerasForTrack(trackName);
    }

    public synchronized List<Location> getAllCameras()
    {
        return gridCameraRepository.getAllCameras();
    }

    public synchronized Location getGridLocation(String trackName, int gridId)
    {
        return gridCameraRepository.getGridLocation(trackName, gridId);
    }

    public synchronized void addCamera(int id, String trackName, Location loc)
    {
        gridCameraRepository.addCamera(id, trackName, loc);
    }

    public synchronized boolean removeCamera(String trackName, int cameraId)
    {
        return gridCameraRepository.removeCamera(trackName, cameraId);
    }

    public synchronized List<Location> getCameras(String trackName)
    {
        return gridCameraRepository.getCameras(trackName);
    }

    // ---- TimeTrialRepository ----
    public synchronized List<PlayerTime> getLeaderboardJava(String trackName)
    {
        return timeTrialRepository.getLeaderboardJava(trackName);
    }

    public synchronized List<PlayerTime> getLeaderboardBedrock(String trackName)
    {
        return timeTrialRepository.getLeaderboardBedrock(trackName);
    }

    public synchronized Map<Integer, Double> getCheckpointTimes(
        UUID playerUUID,
        String trackName
    )
    {
        return timeTrialRepository.getCheckpointTimes(playerUUID, trackName);
    }

    public synchronized List<Map<String, Object>> getAllTimesOnTrackByPlayer(
        String trackName,
        String playerName,
        int page
    )
    {
        return timeTrialRepository.getAllTimesOnTrackByPlayer(trackName, playerName, page);
    }

    public synchronized List<Map<String, Object>> getAllTimesOnTrack(
        String trackName,
        int page
    )
    {
        return timeTrialRepository.getAllTimesOnTrack(trackName, page);
    }

    public synchronized boolean setTrackMedalTime(String trackNameWS, String medalType, double timeSeconds)
    {
        return timeTrialRepository.setTrackMedalTime(trackNameWS, medalType, timeSeconds);
    }

    public synchronized Map<String, Double> getAllTrackMedalTimes(String trackNameWS)
    {
        return timeTrialRepository.getAllTrackMedalTimes(trackNameWS);
    }

    public synchronized boolean playerHasMedal(UUID uuid, String trackNameWS, String medalType)
    {
        return timeTrialRepository.playerHasMedal(uuid, trackNameWS, medalType);
    }

    public synchronized boolean grantMedal(UUID uuid, String trackNameWS, String medalType, double timeSeconds)
    {
        return timeTrialRepository.grantMedal(uuid, trackNameWS, medalType, timeSeconds);
    }

    public synchronized Map<String, Double> getPlayerMedals(UUID uuid, String trackNameWS)
    {
        return timeTrialRepository.getPlayerMedals(uuid, trackNameWS);
    }

    public synchronized List<PlayerTime> getLeaderboard(String trackName)
    {
        return timeTrialRepository.getLeaderboard(trackName);
    }

    public void saveCheckpointTimes(
        Connection conn,
        UUID playerUUID,
        String trackName,
        Integer newTimetrialId,
        double newTime,
        int newCheckpointsCount,
        boolean newFinished
    ) throws SQLException
    {
        timeTrialRepository.saveCheckpointTimes(conn, playerUUID, trackName, newTimetrialId, newTime, newCheckpointsCount, newFinished);
    }

    void executeCheckpointBatch(
        Connection conn,
        String sql,
        List<TimerUtils.CheckpointData> checkpoints,
        UUID uuid,
        String track,
        int tid
    ) throws SQLException
    {
        timeTrialRepository.executeCheckpointBatch(conn, sql, checkpoints, uuid, track, tid);
    }

    public synchronized void saveFullTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int checkpointsReached
    )
    {
        timeTrialRepository.saveFullTime(playerUUID, playerName, trackName, time, checkpointsReached);
    }

    OfficialTime legacyOfficialTime(double seconds)
    {
        return timeTrialRepository.legacyOfficialTime(seconds);
    }

    public synchronized void saveSoloFullTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        OfficialTime officialTime,
        int checkpointsReached
    )
    {
        timeTrialRepository.saveSoloFullTime(playerUUID, playerName, trackName, officialTime, checkpointsReached);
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
    ) throws SQLException
    {
        return timeTrialRepository.insertSoloTime(conn, trackNameWS, playerUUID, playerName, officialSeconds, checkpointsReached, platform, officialTime);
    }

    public synchronized void savePartialTime(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int lastCheckpoint
    )
    {
        timeTrialRepository.savePartialTime(playerUUID, playerName, trackName, time, lastCheckpoint);
    }

    public synchronized Object[] getPlayerBestTime(
        String playerName,
        String trackName
    )
    {
        return timeTrialRepository.getPlayerBestTime(playerName, trackName);
    }

    public synchronized OfficialTime getPlayerBestOfficialTime(
        String playerName,
        String trackName
    )
    {
        return timeTrialRepository.getPlayerBestOfficialTime(playerName, trackName);
    }

    public synchronized OfficialTime getPlayerBestOfficialTime(
        UUID playerUUID,
        String trackName
    )
    {
        return timeTrialRepository.getPlayerBestOfficialTime(playerUUID, trackName);
    }

    public synchronized Double getPlayerBestFinishedTime(UUID uuid, String trackName)
    {
        return timeTrialRepository.getPlayerBestFinishedTime(uuid, trackName);
    }

    public synchronized int getPlayerRank(UUID playerUUID, String trackNameWS)
    {
        return timeTrialRepository.getPlayerRank(playerUUID, trackNameWS);
    }

    public synchronized List<TrackRecord> getTopTimes(String trackName)
    {
        return timeTrialRepository.getTopTimes(trackName);
    }

    public synchronized Double getBestTime(String trackName)
    {
        return timeTrialRepository.getBestTime(trackName);
    }

    public synchronized Map<String, Double> getAllBestTimes()
    {
        return timeTrialRepository.getAllBestTimes();
    }

    public synchronized Map<String, Double> getPlayerAllBestTimes(String playerName)
    {
        return timeTrialRepository.getPlayerAllBestTimes(playerName);
    }

    public synchronized void resetPlayerTimes(
        String playerUUID,
        String trackNameWS
    )
    {
        timeTrialRepository.resetPlayerTimes(playerUUID, trackNameWS);
    }

    public synchronized void clearCheckpointTimesForTrack(String trackName)
    {
        timeTrialRepository.clearCheckpointTimesForTrack(trackName);
    }

    public synchronized boolean deletePlayerBestTimeOnTrack(
        String trackName,
        String playerName
    )
    {
        return timeTrialRepository.deletePlayerBestTimeOnTrack(trackName, playerName);
    }

    public synchronized boolean deletePlayerAllTimes(String playerName)
    {
        return timeTrialRepository.deletePlayerAllTimes(playerName);
    }

    public synchronized boolean deleteAllTimes(
        String trackName,
        String player
    )
    {
        return timeTrialRepository.deleteAllTimes(trackName, player);
    }

    public synchronized boolean resetAllTrackTimes(String trackNameWS)
    {
        return timeTrialRepository.resetAllTrackTimes(trackNameWS);
    }

    public synchronized Integer getPlayerTimeId(
        String trackNameWS,
        UUID playerUUID,
        double bestTime
    ) throws SQLException
    {
        return timeTrialRepository.getPlayerTimeId(trackNameWS, playerUUID, bestTime);
    }

    public void saveFullTimeAsync(
        UUID playerUUID,
        String playerName,
        String trackName,
        double time,
        int checkpointsReached
    )
    {
        timeTrialRepository.saveFullTimeAsync(playerUUID, playerName, trackName, time, checkpointsReached);
    }

    public CompletableFuture<Object[]> getPlayerBestTimeAsync(
        String playerName,
        String trackName
    )
    {
        return timeTrialRepository.getPlayerBestTimeAsync(playerName, trackName);
    }

    public CompletableFuture<Integer> getPlayerRankAsync(
        UUID playerUUID,
        String trackNameWS
    )
    {
        return timeTrialRepository.getPlayerRankAsync(playerUUID, trackNameWS);
    }

    // ---- BoatUtilsRepository ----
    public synchronized void setStepHigh(
        String trackNameWS,
        double stepHeight
    )
    {
        boatUtilsRepository.setStepHigh(trackNameWS, stepHeight);
    }

    public synchronized Double getStepHigh(String trackNameWS)
    {
        return boatUtilsRepository.getStepHigh(trackNameWS);
    }

    public synchronized void setDefaultSlipperiness(
        String trackNameWS,
        double value
    )
    {
        boatUtilsRepository.setDefaultSlipperiness(trackNameWS, value);
    }

    public synchronized void setFallDamage(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setFallDamage(trackNameWS, value);
    }

    public synchronized void setWaterElevation(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setWaterElevation(trackNameWS, value);
    }

    public synchronized void setJumpForce(String trackNameWS, double value)
    {
        boatUtilsRepository.setJumpForce(trackNameWS, value);
    }

    public synchronized void setGravity(String trackNameWS, double value)
    {
        boatUtilsRepository.setGravity(trackNameWS, value);
    }

    public synchronized void setYawAcceleration(
        String trackNameWS,
        double value
    )
    {
        boatUtilsRepository.setYawAcceleration(trackNameWS, value);
    }

    public synchronized void setForwardAcceleration(
        String trackNameWS,
        double value
    )
    {
        boatUtilsRepository.setForwardAcceleration(trackNameWS, value);
    }

    public synchronized void setBackwardAcceleration(
        String trackNameWS,
        double value
    )
    {
        boatUtilsRepository.setBackwardAcceleration(trackNameWS, value);
    }

    public synchronized void setTurningForwardAcceleration(
        String trackNameWS,
        double value
    )
    {
        boatUtilsRepository.setTurningForwardAcceleration(trackNameWS, value);
    }

    public synchronized void setAllowAccelerationStacking(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setAllowAccelerationStacking(trackNameWS, value);
    }

    public synchronized void setUnderwaterControl(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setUnderwaterControl(trackNameWS, value);
    }

    public synchronized void setSurfaceWaterControl(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setSurfaceWaterControl(trackNameWS, value);
    }

    public synchronized void setCoyoteTime(String trackNameWS, int value)
    {
        boatUtilsRepository.setCoyoteTime(trackNameWS, value);
    }

    public synchronized void setWaterJumping(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setWaterJumping(trackNameWS, value);
    }

    public synchronized void setSwimForce(String trackNameWS, double value)
    {
        boatUtilsRepository.setSwimForce(trackNameWS, value);
    }

    public synchronized void setCollisionMode(String trackNameWS, int value)
    {
        boatUtilsRepository.setCollisionMode(trackNameWS, value);
    }

    public synchronized void setAirStepping(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setAirStepping(trackNameWS, value);
    }

    public synchronized void setTenStepInterpolation(
        String trackNameWS,
        boolean value
    )
    {
        boatUtilsRepository.setTenStepInterpolation(trackNameWS, value);
    }

    public synchronized void resetBoatUtilsSettings(String trackNameWS)
    {
        boatUtilsRepository.resetBoatUtilsSettings(trackNameWS);
    }

    public synchronized boolean replaceAllBoatUtilsSettings(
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
    )
    {
        return boatUtilsRepository.replaceAllBoatUtilsSettings(trackNameWS, stepHeight, defaultSlipperiness, fallDamage, waterElevation, airControl, jumpForce, gravity, yawAcceleration, forwardAcceleration, backwardAcceleration, turningForwardAcceleration, allowAccelerationStacking, underwaterControl, surfaceWaterControl, coyoteTime, waterJumping, swimForce, collisionMode, airStepping, tenStepInterpolation, collisionResolution, customSlipperiness, perBlockSetting, walltapMultiplier, jumps, scale, stepUpSlipperiness, fixDoubleWaterElevation, lateralSlipperiness, brakeSlipperiness, multiStepping, maxSpeed, maxSpeedResistance, honeyCompatibility);
    }

    public synchronized void applyGroupModeValues(
        String trackNameWS,
        float stepHeight,
        float defaultSlipperiness,
        boolean fallDamage,
        boolean waterElevation,
        boolean airControl,
        Float jumpForce
    )
    {
        boatUtilsRepository.applyGroupModeValues(trackNameWS, stepHeight, defaultSlipperiness, fallDamage, waterElevation, airControl, jumpForce);
    }

    public synchronized void setCollisionResolution(
        String trackNameWS,
        int value
    )
    {
        boatUtilsRepository.setCollisionResolution(trackNameWS, value);
    }

    public synchronized void setWalltapMultiplier(String trackNameWS, float value)
    {
        boatUtilsRepository.setWalltapMultiplier(trackNameWS, value);
    }

    public synchronized void setJumps(String trackNameWS, int value)
    {
        boatUtilsRepository.setJumps(trackNameWS, value);
    }

    public synchronized void setScale(String trackNameWS, float value)
    {
        boatUtilsRepository.setScale(trackNameWS, value);
    }

    public synchronized void setStepUpSlipperiness(String trackNameWS, float value)
    {
        boatUtilsRepository.setStepUpSlipperiness(trackNameWS, value);
    }

    public synchronized void setFixDoubleWaterElevation(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setFixDoubleWaterElevation(trackNameWS, value);
    }

    public synchronized void setLateralSlipperiness(String trackNameWS, float value)
    {
        boatUtilsRepository.setLateralSlipperiness(trackNameWS, value);
    }

    public synchronized void setBrakeSlipperiness(String trackNameWS, float value)
    {
        boatUtilsRepository.setBrakeSlipperiness(trackNameWS, value);
    }

    public synchronized void setMultiStepping(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setMultiStepping(trackNameWS, value);
    }

    public synchronized void setMaxSpeed(String trackNameWS, float value)
    {
        boatUtilsRepository.setMaxSpeed(trackNameWS, value);
    }

    public synchronized void setMaxSpeedResistance(String trackNameWS, float value)
    {
        boatUtilsRepository.setMaxSpeedResistance(trackNameWS, value);
    }

    public synchronized void setHoneyCompatibility(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setHoneyCompatibility(trackNameWS, value);
    }

    public synchronized void setCollisionFilter(String trackNameWS, String value)
    {
        boatUtilsRepository.setCollisionFilter(trackNameWS, value);
    }

    public synchronized Double getDefaultSlipperiness(String trackNameWS)
    {
        return boatUtilsRepository.getDefaultSlipperiness(trackNameWS);
    }

    public synchronized Boolean getFallDamage(String trackNameWS)
    {
        return boatUtilsRepository.getFallDamage(trackNameWS);
    }

    public synchronized Boolean getWaterElevation(String trackNameWS)
    {
        return boatUtilsRepository.getWaterElevation(trackNameWS);
    }

    public synchronized Double getJumpForce(String trackNameWS)
    {
        return boatUtilsRepository.getJumpForce(trackNameWS);
    }

    public synchronized Double getGravity(String trackNameWS)
    {
        return boatUtilsRepository.getGravity(trackNameWS);
    }

    public synchronized Double getYawAcceleration(String trackNameWS)
    {
        return boatUtilsRepository.getYawAcceleration(trackNameWS);
    }

    public synchronized Double getForwardAcceleration(String trackNameWS)
    {
        return boatUtilsRepository.getForwardAcceleration(trackNameWS);
    }

    public synchronized Double getBackwardAcceleration(String trackNameWS)
    {
        return boatUtilsRepository.getBackwardAcceleration(trackNameWS);
    }

    public synchronized Double getTurningForwardAcceleration(
        String trackNameWS
    )
    {
        return boatUtilsRepository.getTurningForwardAcceleration(trackNameWS);
    }

    public synchronized Boolean getAllowAccelerationStacking(
        String trackNameWS
    )
    {
        return boatUtilsRepository.getAllowAccelerationStacking(trackNameWS);
    }

    public synchronized Boolean getUnderwaterControl(String trackNameWS)
    {
        return boatUtilsRepository.getUnderwaterControl(trackNameWS);
    }

    public synchronized Integer getCoyoteTime(String trackNameWS)
    {
        return boatUtilsRepository.getCoyoteTime(trackNameWS);
    }

    public synchronized Boolean getWaterJumping(String trackNameWS)
    {
        return boatUtilsRepository.getWaterJumping(trackNameWS);
    }

    public synchronized Double getSwimForce(String trackNameWS)
    {
        return boatUtilsRepository.getSwimForce(trackNameWS);
    }

    public synchronized Integer getCollisionMode(String trackNameWS)
    {
        return boatUtilsRepository.getCollisionMode(trackNameWS);
    }

    public synchronized Boolean getAirStepping(String trackNameWS)
    {
        return boatUtilsRepository.getAirStepping(trackNameWS);
    }

    public synchronized Boolean getTenStepInterpolation(String trackNameWS)
    {
        return boatUtilsRepository.getTenStepInterpolation(trackNameWS);
    }

    public synchronized Integer getCollisionResolution(String trackNameWS)
    {
        return boatUtilsRepository.getCollisionResolution(trackNameWS);
    }

    public synchronized String getPerBlockSetting(String trackNameWS)
    {
        return boatUtilsRepository.getPerBlockSetting(trackNameWS);
    }

    public synchronized Boolean getSurfaceWaterControl(String trackNameWS)
    {
        return boatUtilsRepository.getSurfaceWaterControl(trackNameWS);
    }

    public synchronized boolean isBoatUtilsExclusive(String trackNameWS)
    {
        return boatUtilsRepository.isBoatUtilsExclusive(trackNameWS);
    }

    public synchronized Map<String, Object> getBoatUtilsRaw(
        String trackNameWS
    )
    {
        return boatUtilsRepository.getBoatUtilsRaw(trackNameWS);
    }

    public synchronized void setPerBlockSetting(
        String trackNameWS,
        String value
    )
    {
        boatUtilsRepository.setPerBlockSetting(trackNameWS, value);
    }

    public synchronized boolean trackHaveBoatUtils(String trackNameWS)
    {
        return boatUtilsRepository.trackHaveBoatUtils(trackNameWS);
    }

    public synchronized void addCustomSlipperiness(
        String trackNameWS,
        String blockId,
        float value
    )
    {
        boatUtilsRepository.addCustomSlipperiness(trackNameWS, blockId, value);
    }

    public synchronized boolean removeCustomSlipperiness(
        String trackNameWS,
        String blockId
    )
    {
        return boatUtilsRepository.removeCustomSlipperiness(trackNameWS, blockId);
    }

    public synchronized void resetCustomSlipperiness(String trackNameWS)
    {
        boatUtilsRepository.resetCustomSlipperiness(trackNameWS);
    }

    public synchronized Map<String, Float> getCustomSlipperiness(
        String trackNameWS
    )
    {
        return boatUtilsRepository.getCustomSlipperiness(trackNameWS);
    }

    synchronized void saveCustomSlipperiness(
        String trackNameWS,
        Map<String, Float> map
    )
    {
        boatUtilsRepository.saveCustomSlipperiness(trackNameWS, map);
    }

    public synchronized void setAirControl(String trackNameWS, boolean value)
    {
        boatUtilsRepository.setAirControl(trackNameWS, value);
    }

    public synchronized Boolean getAirControl(String trackNameWS)
    {
        return boatUtilsRepository.getAirControl(trackNameWS);
    }

    // ---- DuelRepository ----
    public synchronized Map<UUID, Long> getBestTimesForDuel(int duelId)
    {
        return duelRepository.getBestTimesForDuel(duelId);
    }

    public int getplayerpositiononduel(int duelId, Player player)
    {
        return duelRepository.getplayerpositiononduel(duelId, player);
    }

    public void setDuelState(int duelId, String newState)
    {
        duelRepository.setDuelState(duelId, newState);
    }

    public synchronized boolean isPlayerInActiveDuel(UUID playerUUID)
    {
        return duelRepository.isPlayerInActiveDuel(playerUUID);
    }

    public synchronized Map<String, Object> getEloRecord(UUID uuid)
    {
        return duelRepository.getEloRecord(uuid);
    }

    public synchronized int getElo(UUID uuid)
    {
        return duelRepository.getElo(uuid);
    }

    public synchronized void setElo(UUID uuid, int elo, boolean won)
    {
        duelRepository.setElo(uuid, elo, won);
    }

    public synchronized List<Map<String, Object>> getEloLeaderboard(int limit)
    {
        return duelRepository.getEloLeaderboard(limit);
    }

    public synchronized List<Map<String, Object>> getRecentDuelsForPlayer(String uuid, int limit)
    {
        return duelRepository.getRecentDuelsForPlayer(uuid, limit);
    }

    public synchronized List<Player> getPlayersInDuel(int duelId)
    {
        return duelRepository.getPlayersInDuel(duelId);
    }

    public synchronized void createDuel(
        Player owner,
        List<Player> participants,
        String trackNameWS,
        int laps,
        int timeLimit,
        boolean lonely
    )
    {
        duelRepository.createDuel(owner, participants, trackNameWS, laps, timeLimit, lonely);
    }

    public synchronized List<UUID> getActivePlayersInDuel(int duelId)
    {
        return duelRepository.getActivePlayersInDuel(duelId);
    }

    public synchronized int getActiveDuelId(UUID uuid)
    {
        return duelRepository.getActiveDuelId(uuid);
    }

    public void setDuelStateWithWinner(
        int duelId,
        String state,
        UUID winnerUUID
    )
    {
        duelRepository.setDuelStateWithWinner(duelId, state, winnerUUID);
    }

    public synchronized Object[] getPlayerBestTimeOnDuel(
        UUID uuid,
        int duelId
    )
    {
        return duelRepository.getPlayerBestTimeOnDuel(uuid, duelId);
    }

    public synchronized void saveDuelLapTime(
        UUID playerUUID,
        String playerName,
        int duelId,
        int lapNumber,
        double lapTime,
        String trackName
    )
    {
        duelRepository.saveDuelLapTime(playerUUID, playerName, duelId, lapNumber, lapTime, trackName);
    }

    public synchronized void saveDuelFinalTime(
        UUID playerUUID,
        String playerName,
        int duelId,
        double totalTime,
        String trackName
    )
    {
        duelRepository.saveDuelFinalTime(playerUUID, playerName, duelId, totalTime, trackName);
    }

    public synchronized Double getPlayerBestLapTimeInDuel(
        UUID playerUUID,
        int duelId
    )
    {
        return duelRepository.getPlayerBestLapTimeInDuel(playerUUID, duelId);
    }

    public synchronized void saveDuelCheckpointTime(
        UUID playerUUID,
        int duelId,
        String trackName,
        int checkpointId,
        double time
    )
    {
        duelRepository.saveDuelCheckpointTime(playerUUID, duelId, trackName, checkpointId, time);
    }

    public synchronized Map<Integer, Double> getDuelCheckpointTimes(
        UUID playerUUID,
        int duelId
    )
    {
        return duelRepository.getDuelCheckpointTimes(playerUUID, duelId);
    }

    public synchronized void clearDuelCheckpointTimes(
        UUID playerUUID,
        int duelId
    )
    {
        duelRepository.clearDuelCheckpointTimes(playerUUID, duelId);
    }

    // ---- GimmickRepository ----
    GimmickConfig readGimmick(ResultSet rs) throws SQLException
    {
        return gimmickRepository.readGimmick(rs);
    }

    public synchronized List<GimmickConfig> getAllGimmicks()
    {
        return gimmickRepository.getAllGimmicks();
    }

    public synchronized GimmickConfig getGimmick(
        String trackNameWS,
        String name
    )
    {
        return gimmickRepository.getGimmick(trackNameWS, name);
    }

    public synchronized int insertGimmick(GimmickConfig gimmick)
    {
        return gimmickRepository.insertGimmick(gimmick);
    }

    public synchronized void updateGimmick(GimmickConfig gimmick)
    {
        gimmickRepository.updateGimmick(gimmick);
    }

    public synchronized void deleteGimmick(int gimmickId)
    {
        gimmickRepository.deleteGimmick(gimmickId);
    }

    public synchronized List<HeatGimmickRow> getHeatGimmicks(int heatId)
    {
        return gimmickRepository.getHeatGimmicks(heatId);
    }

    public synchronized boolean addHeatGimmick(
        int heatId,
        int gimmickId,
        int triggerLap
    )
    {
        return gimmickRepository.addHeatGimmick(heatId, gimmickId, triggerLap);
    }

    public synchronized void removeHeatGimmick(int heatId, int gimmickId)
    {
        gimmickRepository.removeHeatGimmick(heatId, gimmickId);
    }

    public synchronized void removeAllHeatGimmicks(int heatId)
    {
        gimmickRepository.removeAllHeatGimmicks(heatId);
    }

    // ---- PitStopRepository ----
    public synchronized boolean savePitStopStart(
        String trackName,
        Location min,
        Location max
    )
    {
        return pitStopRepository.savePitStopStart(trackName, min, max);
    }

    public synchronized boolean savePitStopEntry(
        String trackName,
        Location min,
        Location max
    )
    {
        return pitStopRepository.savePitStopEntry(trackName, min, max);
    }

    public synchronized boolean savePitStopExit(
        String trackName,
        Location min,
        Location max
    )
    {
        return pitStopRepository.savePitStopExit(trackName, min, max);
    }

    public synchronized boolean savePitStopArea(
        String trackName,
        Location min,
        Location max
    )
    {
        return pitStopRepository.savePitStopArea(trackName, min, max);
    }

    public synchronized boolean removePitStop(String trackName)
    {
        return pitStopRepository.removePitStop(trackName);
    }

    public synchronized List<PitStopData> getAllPitStops()
    {
        return pitStopRepository.getAllPitStops();
    }

    Location createLocation(World world, ResultSet rs, String prefix)
        throws SQLException
    {
        return pitStopRepository.createLocation(world, rs, prefix);
    }

    // ---- TeamRepository ----
    public int createTeam(String name, UUID creatorUUID) throws SQLException
    {
        return teamRepository.createTeam(name, creatorUUID);
    }

    public boolean deleteTeam(int teamId) throws SQLException
    {
        return teamRepository.deleteTeam(teamId);
    }

    public List<Team> getAllTeams() throws SQLException
    {
        return teamRepository.getAllTeams();
    }

    public Team getTeam(int teamId) throws SQLException
    {
        return teamRepository.getTeam(teamId);
    }

    public Team getTeamByName(String name) throws SQLException
    {
        return teamRepository.getTeamByName(name);
    }

    public boolean isTeamNameAvailable(String name) throws SQLException
    {
        return teamRepository.isTeamNameAvailable(name);
    }

    public List<UUID> getTeamPlayers(int teamId) throws SQLException
    {
        return teamRepository.getTeamPlayers(teamId);
    }

    public void addPlayerToTeam(int teamId, UUID playerUUID) throws SQLException
    {
        teamRepository.addPlayerToTeam(teamId, playerUUID);
    }

    public void removePlayerFromTeam(int teamId, UUID playerUUID) throws SQLException
    {
        teamRepository.removePlayerFromTeam(teamId, playerUUID);
    }

    public int createTeamHeatEntry(int heatId, int teamId, UUID activeDriverUUID, int startPosition) throws SQLException
    {
        return teamRepository.createTeamHeatEntry(heatId, teamId, activeDriverUUID, startPosition);
    }

    public void updateTeamHeatEntry(int dbId, UUID activeDriverUUID, int currentLap, int currentCheckpoint, int pits, int laps, boolean finished, int lastSwapLap) throws SQLException
    {
        teamRepository.updateTeamHeatEntry(dbId, activeDriverUUID, currentLap, currentCheckpoint, pits, laps, finished, lastSwapLap);
    }

    public List<TeamHeatEntry> getTeamHeatEntries(int heatId, Heats heat) throws SQLException
    {
        return teamRepository.getTeamHeatEntries(heatId, heat);
    }

    public void removeTeamHeatEntry(int dbId) throws SQLException
    {
        teamRepository.removeTeamHeatEntry(dbId);
    }

    public void createTeamLap(int teamHeatEntryId, long lapStart, long lapEnd, boolean pitted) throws SQLException
    {
        teamRepository.createTeamLap(teamHeatEntryId, lapStart, lapEnd, pitted);
    }

    public List<long[]> getTeamLaps(int teamHeatEntryId) throws SQLException
    {
        return teamRepository.getTeamLaps(teamHeatEntryId);
    }
}
