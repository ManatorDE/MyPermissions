package de.manator.mypermissions.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConfigFileTest {

	@TempDir
	Path folder;

	private ConfigFile load() {
		return new ConfigFile(folder.toFile(), "config.yml");
	}

	@Test
	void createsSafeDefaults() {
		ConfigFile config = load();

		assertFalse(config.isWebServerEnabled());
		assertEquals(8080, config.getWebserverPort());
		assertEquals("admin", config.getUsername());
		assertTrue(config.getEssentialsDisplayNameDisabled());
		assertFalse(config.isPrefixSpaceEnabled());
		assertFalse(config.isSuffixSpaceEnabled());
	}

	@Test
	void generatesAPasswordOnlyOnce() {
		ConfigFile first = load();
		assertTrue(first.isPasswordGenerated());
		assertTrue(first.getPassword().length() >= 20);

		ConfigFile second = load();
		assertFalse(second.isPasswordGenerated());
		assertEquals(first.getPassword(), second.getPassword());
	}

	@ParameterizedTest
	@ValueSource(strings = { "Web-Password: admin", "Web-Password:", "Web-Password:   " })
	void replacesUnsafePasswords(String line) throws IOException {
		Files.writeString(folder.resolve("config.yml"), line + "\n");

		ConfigFile config = load();

		assertTrue(config.isPasswordGenerated());
		assertNotEquals("admin", config.getPassword());
		assertFalse(config.getPassword().isBlank());
	}

	@Test
	void addsMissingDatabaseSettings() throws IOException {
		Files.writeString(folder.resolve("config.yml"), "Storage: database\nDatabase-Name: test\n");
		ConfigFile config = load();
		assertTrue(config.isDatabaseEnabled());
		assertEquals("jdbc:mariadb://localhost:3306/test", config.getDatabaseUrl());
		assertEquals("root", config.getDatabaseUser());
		assertEquals("", config.getDatabasePassword());

		Files.writeString(folder.resolve("config.yml"), "Storage: database\n");
		config.reload();
		assertEquals("jdbc:mariadb://localhost:3306/minecraft", config.getDatabaseUrl());
		assertEquals("root", config.getDatabaseUser());
	}

	@Test
	void keepsExistingValues() throws IOException {
		Files.writeString(folder.resolve("config.yml"), """
				Web-Username: marc
				Web-Password: my: secret
				Webserver-Port: 9000
				Webserver-Enabled: true
				""");

		ConfigFile config = load();

		assertEquals("marc", config.getUsername());
		assertEquals("my: secret", config.getPassword());
		assertEquals(9000, config.getWebserverPort());
		assertTrue(config.isWebServerEnabled());
	}

	@Test
	void savesChangedSettings() {
		ConfigFile config = load();
		config.setPrefixSpaceEnabled(true);
		config.setSuffixSpaceEnabled(true);
		config.setEssentialsDisplayNameDisabled(false);

		ConfigFile reloaded = load();

		assertTrue(reloaded.isPrefixSpaceEnabled());
		assertTrue(reloaded.isSuffixSpaceEnabled());
		assertFalse(reloaded.getEssentialsDisplayNameDisabled());
	}
}
