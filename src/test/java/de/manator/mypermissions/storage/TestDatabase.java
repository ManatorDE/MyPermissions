package de.manator.mypermissions.storage;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * An empty database for a test. It is a real MariaDB or MySQL server if the environment variable TEST_DATABASE has
 * its address, for example {@code localhost:3306/test}, with TEST_DATABASE_USER and TEST_DATABASE_PASSWORD. Its
 * tables get deleted! Without the variable, it is a database in the memory.
 */
public class TestDatabase implements AutoCloseable {

	public static final String ADDRESS = System.getenv("TEST_DATABASE");
	public static final String USER = System.getenv().getOrDefault("TEST_DATABASE_USER", "root");
	public static final String PASSWORD = System.getenv().getOrDefault("TEST_DATABASE_PASSWORD", "");

	private final String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
	private final List<SqlStorage> servers = new ArrayList<>();
	private volatile boolean down = false;

	public TestDatabase() throws SQLException {
		if (ADDRESS != null) {
			run("DROP TABLE IF EXISTS mypermissions_groups, mypermissions_players, mypermissions_settings, mypermissions_changes");
		}
	}

	private Connection connect() throws SQLException {
		return ADDRESS == null ? DriverManager.getConnection(url)
				: new org.mariadb.jdbc.Driver().connect("jdbc:mariadb://" + ADDRESS, properties());
	}

	private static java.util.Properties properties() {
		java.util.Properties properties = new java.util.Properties();
		properties.setProperty("user", USER);
		properties.setProperty("password", PASSWORD);
		return properties;
	}

	/** Runs a command and returns the first value of the result */
	public String run(String sql) throws SQLException {
		try (Connection connection = connect(); Statement statement = connection.createStatement()) {
			if (!statement.execute(sql)) {
				return null;
			}
			var row = statement.getResultSet();
			return row.next() ? row.getString(1) : null;
		}
	}

	/** Creates the storage of another server that uses this database */
	public SqlStorage createServer() {
		SqlStorage server = new SqlStorage(() -> {
			if (down) {
				throw new SQLException("The test turned the database off", "08001");
			}
			Connection connection = connect();
			// Existing connections break too if the database is turned off
			return (Connection) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { Connection.class },
					(proxy, method, args) -> {
						if (down && !method.getName().equals("close")) {
							throw new SQLException("The test turned the database off", "08006");
						}
						try {
							return method.invoke(connection, args);
						} catch (java.lang.reflect.InvocationTargetException e) {
							throw e.getCause();
						}
					});
		}, ADDRESS == null ? "" : " ENGINE=InnoDB DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin", Logger.getLogger("Test"));
		servers.add(server);
		return server;
	}

	public void setDown(boolean down) {
		this.down = down;
	}

	@Override
	public void close() throws SQLException {
		servers.forEach(SqlStorage::stop);
		if (ADDRESS == null) {
			run("SHUTDOWN");
		}
	}
}
