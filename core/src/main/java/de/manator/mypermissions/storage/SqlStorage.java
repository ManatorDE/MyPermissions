package de.manator.mypermissions.storage;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.mariadb.jdbc.Driver;

import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;

/**
 * Saves groups and players in a MariaDB or MySQL database that several servers can share.
 * <p>
 * Changes are written by a thread of their own, so the server never waits for them. If the database
 * can't be reached, they wait until it is back. Every change is also written into a table of changes,
 * in which the other servers look every second.
 * @author ManatorDE
 */
public class SqlStorage implements Storage {

	/**
	 * Gets told what other servers changed. The methods run on the thread of the database.
	 */
	public interface Listener {
		/**
		 * Also gets the changes of this server after they were written
		 * @param name The name of the player
		 * @param data The new data, or null if there is no player with this name anymore
		 */
		void playerChanged(String name, PlayerData data);

		/** Groups or the default group changed */
		void groupsChanged();

		/** So much changed or was missed that everything has to be read again */
		void everythingChanged();
	}

	/**
	 * Opens connections
	 */
	@FunctionalInterface
	public interface Connector {
		/**
		 * @return A new connection
		 * @throws SQLException If the database can't be reached
		 */
		Connection connect() throws SQLException;
	}

	@FunctionalInterface
	private interface Work<T> {
		T run(Connection connection) throws SQLException;
	}

	/**
	 * Something that has to be written
	 * @param players The names of the players that are affected, empty for groups
	 * @param work The change. It returns what is saved about the players afterwards.
	 */
	private record Write(Set<String> players, Work<Map<String, PlayerData>> work) {
	}

	private static final String CONNECTION_PROBLEM = "08001";
	private static final String PLAYER = "player";
	private static final String GROUP = "group";
	private static final String ALL = "all";
	private static final String DEFAULT_GROUP = "default-group";
	private static final String PLAYER_COLUMNS = "name, player_groups, permissions, negated_permissions, settings";
	private static final String SELECT_PLAYER = "SELECT " + PLAYER_COLUMNS + " FROM mypermissions_players WHERE name = ?";

	/**
	 * Changes with a lower id can be finished later than those with a higher one. That's why the last
	 * seconds are always read again.
	 */
	private static final int OVERLAP_SECONDS = 10;

	/**
	 * After this time, old changes are deleted, and servers that missed them read everything again
	 */
	private static final long KEEP_CHANGES_MINUTES = 60;

	/**
	 * How many changes are written together
	 */
	private static final int BATCH = 500;

	/**
	 * If other servers changed more players at once, it is faster to read everything again
	 */
	private static final int MANY_PLAYERS = 1000;

	private static final List<String> TABLES = List.of("""
			CREATE TABLE IF NOT EXISTS mypermissions_groups (
				name VARCHAR(128) NOT NULL PRIMARY KEY, group_rank INT NOT NULL, prefix TEXT, suffix TEXT, op BOOLEAN NOT NULL,
				parent VARCHAR(128), permissions MEDIUMTEXT NOT NULL, negated_permissions MEDIUMTEXT NOT NULL)""", """
			CREATE TABLE IF NOT EXISTS mypermissions_players (
				name VARCHAR(128) NOT NULL PRIMARY KEY, uuid CHAR(36), player_groups TEXT NOT NULL, permissions MEDIUMTEXT NOT NULL,
				negated_permissions MEDIUMTEXT NOT NULL, settings TEXT NOT NULL, INDEX mypermissions_uuid (uuid))""", """
			CREATE TABLE IF NOT EXISTS mypermissions_settings (
				name VARCHAR(128) NOT NULL PRIMARY KEY, setting_value TEXT)""", """
			CREATE TABLE IF NOT EXISTS mypermissions_changes (
				id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, created TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
				server CHAR(36) NOT NULL, kind VARCHAR(16) NOT NULL, name VARCHAR(128) NOT NULL,
				INDEX mypermissions_created (created))""");

	private final Connector connector;
	private final String tableOptions;
	private final Logger logger;

	/**
	 * Marks the changes of this server, so that it doesn't read them again
	 */
	private final String server = UUID.randomUUID().toString();

	private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
			task -> new Thread(task, "MyPermissions-Database"));

	/**
	 * The changes that still have to be written. Only used while holding its lock.
	 */
	private final Deque<Write> writes = new ArrayDeque<>();

	/**
	 * How many changes of each player still have to be written
	 */
	private final Map<String, Integer> waiting = new ConcurrentHashMap<>();

	private volatile Listener listener;

	/**
	 * True as soon as the groups were read. Before that, nobody knows what a change would overwrite.
	 */
	private volatile boolean ready = false;

	private volatile boolean tablesExist = false;
	private volatile boolean reachable = true;

	/**
	 * Reads for the server, while the thread of the database writes with its own connection
	 */
	private final Session reader = new Session();
	private final Session writer = new Session();

	/**
	 * Reads all players, which can take long
	 */
	private final Session bulkReader = new Session();

	// Only used by the thread of the database
	private final Set<Long> seen = new HashSet<>();
	private long lastChange = -1; // -1 if changes were missed
	private long lastPoll;
	private long lastCleanup;
	private int single = 0; // How many changes have to be written alone, because one of them has a mistake

	/**
	 * The constructor of SqlStorage
	 * @param connector Opens connections
	 * @param tableOptions The end of the commands that create tables, for example the character set
	 * @param logger The logger of the plugin
	 */
	public SqlStorage(Connector connector, String tableOptions, Logger logger) {
		this.connector = connector;
		this.tableOptions = tableOptions;
		this.logger = logger;
	}

	/**
	 * Uses a MariaDB or MySQL server
	 * @param url The address, for example "jdbc:mariadb://localhost:3306/minecraft"
	 * @param user The name of the user
	 * @param password The password
	 * @param logger The logger of the plugin
	 * @return The storage. It connects when it is used the first time.
	 */
	public static SqlStorage connect(String url, String user, String password, Logger logger) {
		Properties properties = new Properties();
		properties.setProperty("user", user);
		properties.setProperty("password", password);
		properties.setProperty("connectTimeout", "3000");
		properties.setProperty("socketTimeout", "10000");
		return new SqlStorage(() -> {
			Connection connection = new Driver().connect(url, properties);
			if (connection == null) {
				throw new SQLException("The address " + url + " is wrong.");
			}
			return connection;
		}, " ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin", logger);
	}

	/**
	 * A connection that is opened again after a problem
	 */
	private final class Session {
		private static final long CHECK_AFTER = 30_000_000_000L;
		private Connection connection;
		private long lastUse;

		synchronized <T> T run(Work<T> work) throws SQLException {
			// Databases close connections that were not used for a long time
			if (connection != null && System.nanoTime() - lastUse > CHECK_AFTER && !connection.isValid(3)) {
				close();
			}
			if (connection == null) {
				try {
					connection = connector.connect();
				} catch (SQLException e) {
					throw new SQLException(e.getMessage(), CONNECTION_PROBLEM, e); // Also if the password is wrong
				}
			}
			try {
				if (!tablesExist) {
					try (Statement statement = connection.createStatement()) {
						for (String table : TABLES) {
							statement.execute(table + tableOptions);
						}
					}
					tablesExist = true;
				}
				connection.setAutoCommit(false);
				T result = work.run(connection);
				connection.commit();
				lastUse = System.nanoTime();
				return result;
			} catch (SQLException | RuntimeException e) {
				close(); // Also takes back what isn't finished
				throw e;
			}
		}

		synchronized void close() {
			if (connection != null) {
				try {
					connection.close();
				} catch (SQLException e) {
					logger.log(Level.FINE, "The connection was already closed", e);
				}
				connection = null;
			}
		}
	}

	/**
	 * Starts to look for changes of other servers. Has to be called before the first reading, so that
	 * no change is missed.
	 * @param newListener Gets the changes. If the database can't be reached yet, it is told as soon as it can.
	 */
	public void start(Listener newListener) {
		listener = newListener;
		try {
			executor.submit(() -> poll(true)).get();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (ExecutionException e) {
			logger.log(Level.SEVERE, "An error occurred while using the database", e);
		}
		executor.scheduleWithFixedDelay(this::work, 1, 1, TimeUnit.SECONDS);
	}

	/**
	 * Writes the last changes and closes the connections
	 */
	public void stop() {
		if (executor.isShutdown()) {
			return;
		}
		executor.execute(this::write);
		executor.shutdown();
		try {
			if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
				executor.shutdownNow();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		int lost = countWrites();
		if (lost > 0) {
			logger.log(Level.SEVERE, "The database can''t be reached, {0} changes could not be saved.", lost);
		}
		reader.close();
		bulkReader.close();
		writer.close();
	}

	private int countWrites() {
		synchronized (writes) {
			return writes.size();
		}
	}

	/**
	 * Runs every second
	 */
	private void work() {
		try {
			if (write()) {
				poll(false);
			}
		} catch (RuntimeException e) { // Otherwise the executor would never run it again
			logger.log(Level.SEVERE, "An error occurred while using the database", e);
		}
	}

	private boolean add(Collection<String> players, Work<Map<String, PlayerData>> work) {
		if (!ready || executor.isShutdown()) {
			return false;
		}
		synchronized (writes) {
			players.forEach(name -> waiting.merge(name, 1, Integer::sum));
			writes.add(new Write(Set.copyOf(players), work));
		}
		executor.execute(() -> {
			if (reachable) { // Otherwise it is tried every second
				write();
			}
		});
		return true;
	}

	@Override
	public boolean isSaving(String player) {
		return waiting.containsKey(player);
	}

	private List<Write> nextWrites() {
		synchronized (writes) {
			return writes.stream().limit(single > 0 ? 1 : BATCH).toList();
		}
	}

	/**
	 * Writes all waiting changes in their order
	 * @return False if the database can't be reached
	 */
	private boolean write() {
		for (List<Write> next = nextWrites(); !next.isEmpty(); next = nextWrites()) {
			Map<String, PlayerData> results = Map.of();
			try {
				results = writer.run(run(next));
				setReachable(null);
			} catch (SQLException e) {
				if (isConflict(e)) {
					return false; // Another server wrote the same at the same time, the next try is in a second
				}
				if (isConnectionProblem(e)) {
					setReachable(e);
					return false;
				}
				if (next.size() > 1) {
					single = next.size();
					continue;
				}
				// Trying it again wouldn't help, but everything else has to go on
				logger.log(Level.SEVERE, "A change could not be saved in the database", e);
			}
			single = Math.max(0, single - 1);
			synchronized (writes) {
				for (Write write : next) {
					writes.remove();
					write.players().forEach(name -> waiting.computeIfPresent(name, (key, count) -> count == 1 ? null : count - 1));
				}
			}
			results.forEach(this::send);
		}
		return true;
	}

	private static Work<Map<String, PlayerData>> run(List<Write> next) {
		return connection -> {
			Map<String, PlayerData> results = new HashMap<>();
			for (Write write : next) {
				results.putAll(write.work().run(connection));
			}
			return results;
		};
	}

	/**
	 * Sends the saved data of a player to the server. It can differ from what this server knows if
	 * another one changed the player at the same time.
	 */
	private void send(String name, PlayerData data) {
		if (listener != null) {
			listener.playerChanged(name, data);
		}
	}

	private static boolean isConflict(SQLException e) {
		return e.getSQLState() != null && e.getSQLState().startsWith("40");
	}

	private static boolean isConnectionProblem(SQLException e) {
		String state = e.getSQLState();
		return state == null || state.startsWith("08") || e instanceof java.sql.SQLTransientException
				|| e instanceof java.sql.SQLRecoverableException;
	}

	private void setReachable(SQLException problem) {
		if (problem != null && reachable) {
			logger.log(Level.SEVERE, "The database can''t be reached. Changes are saved as soon as it is back. {0}", problem.getMessage());
		} else if (problem == null && !reachable) {
			logger.info("The database is back.");
			lastChange = -1;
		}
		reachable = problem == null;
	}

	/**
	 * What other servers changed
	 */
	private static final class Changes {
		private final Set<String> players = new LinkedHashSet<>();
		private final Set<Long> ids = new HashSet<>();
		private boolean groups;
		private boolean all;
		private long last;
	}

	/**
	 * Looks for changes of other servers
	 * @param first True if nothing was read before, so nothing can be outdated
	 */
	private void poll(boolean first) {
		long now = System.nanoTime();
		boolean missed = lastChange < 0 || now - lastPoll > TimeUnit.MINUTES.toNanos(KEEP_CHANGES_MINUTES / 2);
		try {
			Changes changes = writer.run(connection -> selectChanges(connection, missed));
			if (now - lastCleanup > TimeUnit.MINUTES.toNanos(10) || lastCleanup == 0) {
				writer.run(SqlStorage::deleteOldChanges);
				lastCleanup = now;
			}
			setReachable(null);
			lastChange = changes.last;
			lastPoll = now;
			seen.clear();
			seen.addAll(changes.ids);
			if (first) {
				return;
			}
			if (missed || changes.all || changes.players.size() > MANY_PLAYERS) {
				listener.everythingChanged();
				return;
			}
			for (String name : changes.players) {
				send(name, writer.run(connection -> selectPlayer(connection, name, false)));
			}
			if (changes.groups) {
				listener.groupsChanged();
			}
		} catch (SQLException e) {
			setReachable(e);
			lastChange = -1; // Something could be missing, so everything is read again as soon as it works
		}
	}

	private Changes selectChanges(Connection connection, boolean missed) throws SQLException {
		Changes changes = new Changes();
		try (Statement statement = connection.createStatement();
				ResultSet row = statement.executeQuery("SELECT COALESCE(MAX(id), 0) FROM mypermissions_changes")) {
			row.next();
			changes.last = Math.max(row.getLong(1), missed ? 0 : lastChange);
		}
		try (PreparedStatement select = connection.prepareStatement("SELECT id, server, kind, name FROM mypermissions_changes"
				+ " WHERE id > ? OR created > TIMESTAMPADD(SECOND, ?, CURRENT_TIMESTAMP) ORDER BY id")) {
			select.setLong(1, missed ? changes.last : lastChange);
			select.setInt(2, -OVERLAP_SECONDS);
			try (ResultSet row = select.executeQuery()) {
				while (row.next()) {
					long id = row.getLong(1);
					changes.ids.add(id);
					changes.last = Math.max(changes.last, id);
					if (seen.contains(id) || server.equals(row.getString(2))) {
						continue;
					}
					switch (row.getString(3)) {
						case PLAYER -> changes.players.add(row.getString(4));
						case GROUP -> changes.groups = true;
						default -> changes.all = true;
					}
				}
			}
		}
		return changes;
	}

	private static Void deleteOldChanges(Connection connection) throws SQLException {
		try (PreparedStatement delete = connection.prepareStatement(
				"DELETE FROM mypermissions_changes WHERE created < TIMESTAMPADD(MINUTE, ?, CURRENT_TIMESTAMP)")) {
			delete.setLong(1, -KEEP_CHANGES_MINUTES);
			delete.executeUpdate();
		}
		return null;
	}

	private void log(Connection connection, String kind, String name) throws SQLException {
		try (PreparedStatement insert = connection.prepareStatement(
				"INSERT INTO mypermissions_changes (server, kind, name) VALUES (?, ?, ?)")) {
			insert.setString(1, server);
			insert.setString(2, kind);
			insert.setString(3, name);
			insert.executeUpdate();
		}
	}

	private static <T> T read(Session session, Work<T> work) throws IOException {
		try {
			return session.run(work);
		} catch (SQLException e) {
			throw new IOException("The database can't be used: " + e.getMessage(), e);
		}
	}

	/**
	 * Reads a player. That can happen on the main thread, so it doesn't wait for a database that is known to be down.
	 */
	private <T> T readFast(Work<T> work) throws IOException {
		if (!reachable) {
			throw new IOException("The database can't be reached.");
		}
		return read(reader, work);
	}

	/**
	 * Reads everything. Waits until the changes of this server are written, otherwise they would be missing.
	 */
	private <T> T readAll(Work<T> work) throws IOException {
		try {
			if (countWrites() > 0 && !Boolean.TRUE.equals(executor.submit(this::write).get(5, TimeUnit.MINUTES))) {
				throw new IOException("The database can't be reached.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("The server stops.", e);
		} catch (ExecutionException | TimeoutException | RejectedExecutionException e) {
			throw new IOException("The database doesn't answer.", e);
		}
		return read(bulkReader, work);
	}

	private static String join(List<String> lines) {
		return String.join("\n", lines);
	}

	private static List<String> split(String text) {
		return text == null ? List.of() : text.lines().filter(line -> !line.isBlank()).toList();
	}

	@Override
	public SavedGroups readGroups() throws IOException {
		SavedGroups saved = readAll(connection -> {
			List<GroupData> groups = new ArrayList<>();
			try (Statement statement = connection.createStatement();
					ResultSet row = statement.executeQuery("SELECT name, group_rank, prefix, suffix, op, parent, permissions,"
							+ " negated_permissions FROM mypermissions_groups ORDER BY name")) {
				while (row.next()) {
					groups.add(new GroupData(row.getString(1), row.getInt(2), row.getString(3), row.getString(4), row.getBoolean(5),
							row.getString(6), split(row.getString(7)), split(row.getString(8))));
				}
			}
			String defaultGroup = null;
			try (PreparedStatement select = connection.prepareStatement("SELECT setting_value FROM mypermissions_settings WHERE name = ?")) {
				select.setString(1, DEFAULT_GROUP);
				try (ResultSet row = select.executeQuery()) {
					if (row.next()) {
						defaultGroup = row.getString(1);
					}
				}
			}
			return new SavedGroups(groups, Map.of(), defaultGroup);
		});
		ready = true;
		return saved;
	}

	@Override
	public boolean saveGroup(GroupData group) {
		return add(Set.of(), connection -> {
			writeGroup(connection, group);
			log(connection, GROUP, group.name());
			return Map.of();
		});
	}

	private static void writeGroup(Connection connection, GroupData group) throws SQLException {
		try (PreparedStatement insert = connection.prepareStatement("REPLACE INTO mypermissions_groups (name, group_rank, prefix, suffix,"
				+ " op, parent, permissions, negated_permissions) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
			insert.setString(1, group.name());
			insert.setInt(2, group.rank());
			insert.setString(3, group.prefix());
			insert.setString(4, group.suffix());
			insert.setBoolean(5, group.op());
			insert.setString(6, group.parent());
			insert.setString(7, join(group.permissions()));
			insert.setString(8, join(group.negatedPermissions()));
			insert.executeUpdate();
		}
	}

	@Override
	public boolean deleteGroup(String name) {
		return add(Set.of(), connection -> {
			try (PreparedStatement delete = connection.prepareStatement("DELETE FROM mypermissions_groups WHERE name = ?")) {
				delete.setString(1, name);
				delete.executeUpdate();
			}
			log(connection, GROUP, name);
			return Map.of();
		});
	}

	@Override
	public boolean saveDefaultGroup(String name) {
		return add(Set.of(), connection -> {
			writeDefaultGroup(connection, name);
			log(connection, GROUP, DEFAULT_GROUP);
			return Map.of();
		});
	}

	private static void writeDefaultGroup(Connection connection, String name) throws SQLException {
		try (PreparedStatement insert = connection.prepareStatement("REPLACE INTO mypermissions_settings (name, setting_value) VALUES (?, ?)")) {
			insert.setString(1, DEFAULT_GROUP);
			insert.setString(2, name);
			insert.executeUpdate();
		}
	}

	@Override
	public Map<String, PlayerData> readPlayers() throws IOException {
		return readAll(connection -> {
			Map<String, PlayerData> players = new HashMap<>();
			try (Statement statement = connection.createStatement();
					ResultSet row = statement.executeQuery("SELECT name, player_groups, settings FROM mypermissions_players")) {
				while (row.next()) {
					players.put(row.getString(1), PlayerFormat.parse(Map.of(Kind.GROUP, split(row.getString(2))), split(row.getString(3))));
				}
			}
			return players;
		});
	}

	@Override
	public Map<String, PlayerData> readCompletePlayers() throws IOException {
		return readAll(connection -> {
			Map<String, PlayerData> players = new HashMap<>();
			try (Statement statement = connection.createStatement();
					ResultSet row = statement.executeQuery("SELECT " + PLAYER_COLUMNS + " FROM mypermissions_players")) {
				while (row.next()) {
					players.put(row.getString(1), parsePlayer(row));
				}
			}
			return players;
		});
	}

	@Override
	public PlayerData readPlayer(String name) throws IOException {
		return readFast(connection -> selectPlayer(connection, name, false));
	}

	@Override
	public Map<String, PlayerData> findPlayers(String name, UUID uuid) throws IOException {
		return readFast(connection -> {
			Map<String, PlayerData> players = new HashMap<>();
			try (PreparedStatement select = connection.prepareStatement(
					"SELECT " + PLAYER_COLUMNS + " FROM mypermissions_players WHERE name = ? OR uuid = ?")) {
				select.setString(1, name);
				select.setString(2, uuid.toString());
				try (ResultSet row = select.executeQuery()) {
					while (row.next()) {
						players.put(row.getString(1), parsePlayer(row));
					}
				}
			}
			return players;
		});
	}

	private static PlayerData selectPlayer(Connection connection, String name, boolean lock) throws SQLException {
		try (PreparedStatement select = connection.prepareStatement(lock ? SELECT_PLAYER + " FOR UPDATE" : SELECT_PLAYER)) {
			select.setString(1, name);
			try (ResultSet row = select.executeQuery()) {
				return row.next() ? parsePlayer(row) : null;
			}
		}
	}

	private static PlayerData parsePlayer(ResultSet row) throws SQLException {
		return PlayerFormat.parse(Map.of(Kind.GROUP, split(row.getString(2)), Kind.PERMISSION, split(row.getString(3)),
				Kind.NEGATION, split(row.getString(4))), split(row.getString(5)));
	}

	/**
	 * What is saved about a player after a change. It can be null, so {@link Map#of} doesn't work.
	 */
	private static Map<String, PlayerData> result(String name, PlayerData data) {
		Map<String, PlayerData> result = new HashMap<>();
		result.put(name, data);
		return result;
	}

	@Override
	public boolean createPlayer(String name, PlayerData data) {
		return add(Set.of(name), connection -> {
			PlayerData saved = selectPlayer(connection, name, true);
			if (saved != null) {
				return result(name, saved); // Another server was faster
			}
			insertPlayer(connection, name, data);
			log(connection, PLAYER, name);
			return result(name, data);
		});
	}

	private static void insertPlayer(Connection connection, String name, PlayerData data) throws SQLException {
		try (PreparedStatement insert = connection.prepareStatement("INSERT INTO mypermissions_players"
				+ " (uuid, player_groups, permissions, negated_permissions, settings, name) VALUES (?, ?, ?, ?, ?, ?)")) {
			writePlayer(insert, name, data);
		}
	}

	private static void writePlayer(PreparedStatement statement, String name, PlayerData data) throws SQLException {
		fillPlayer(statement, name, data);
		statement.executeUpdate();
	}

	private static void fillPlayer(PreparedStatement statement, String name, PlayerData data) throws SQLException {
		statement.setString(1, data.settings().get("UUID"));
		statement.setString(2, join(PlayerFormat.toLines(data, Kind.GROUP)));
		statement.setString(3, join(PlayerFormat.toLines(data, Kind.PERMISSION)));
		statement.setString(4, join(PlayerFormat.toLines(data, Kind.NEGATION)));
		statement.setString(5, join(PlayerFormat.toLines(data.settings())));
		statement.setString(6, name);
	}

	@Override
	public boolean changePlayer(String name, PlayerData old, PlayerData changed, UnaryOperator<PlayerData> change) {
		return add(Set.of(name), connection -> {
			PlayerData saved = selectPlayer(connection, name, true);
			PlayerData newest = saved == null ? null : change.apply(saved);
			if (saved == null || newest.equals(saved)) {
				return result(name, saved); // Another server renamed the player or already did the same
			}
			try (PreparedStatement update = connection.prepareStatement("UPDATE mypermissions_players SET uuid = ?, player_groups = ?,"
					+ " permissions = ?, negated_permissions = ?, settings = ? WHERE name = ?")) {
				writePlayer(update, name, newest);
			}
			log(connection, PLAYER, name);
			return result(name, newest);
		});
	}

	@Override
	public boolean movePlayer(String oldName, String newName) {
		return add(Set.of(oldName, newName), connection -> {
			if (selectPlayer(connection, oldName, true) != null && selectPlayer(connection, newName, true) == null) {
				try (PreparedStatement update = connection.prepareStatement("UPDATE mypermissions_players SET name = ? WHERE name = ?")) {
					update.setString(1, newName);
					update.setString(2, oldName);
					update.executeUpdate();
				}
				log(connection, PLAYER, oldName);
				log(connection, PLAYER, newName);
			}
			Map<String, PlayerData> result = result(oldName, selectPlayer(connection, oldName, false));
			result.put(newName, selectPlayer(connection, newName, false));
			return result;
		});
	}

	@Override
	public boolean isEmpty() throws IOException {
		return readAll(connection -> {
			try (Statement statement = connection.createStatement();
					ResultSet row = statement.executeQuery("SELECT (SELECT COUNT(*) FROM mypermissions_groups)"
							+ " + (SELECT COUNT(*) FROM mypermissions_players)")) {
				row.next();
				return row.getLong(1) == 0;
			}
		});
	}

	@Override
	public void addAll(SavedGroups groups, Map<String, PlayerData> players) throws IOException {
		readAll(connection -> {
			for (GroupData group : groups.groups()) {
				writeGroup(connection, group);
			}
			writeDefaultGroup(connection, groups.defaultGroup());
			try (PreparedStatement insert = connection.prepareStatement("INSERT INTO mypermissions_players"
					+ " (uuid, player_groups, permissions, negated_permissions, settings, name) VALUES (?, ?, ?, ?, ?, ?)")) {
				int waiting = 0;
				for (Map.Entry<String, PlayerData> player : players.entrySet()) {
					fillPlayer(insert, player.getKey(), player.getValue());
					insert.addBatch();
					if (++waiting % 1000 == 0) {
						insert.executeBatch();
					}
				}
				insert.executeBatch();
			}
			log(connection, ALL, "");
			return null;
		});
	}
}
