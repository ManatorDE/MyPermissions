package de.manator.mypermissions.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

	@ParameterizedTest
	@CsvSource({ "true, true", "TRUE, true", "'true  ', true", "false, false", "nottrue, false", "'', false" })
	void readsSwitchesAsTheyAreTyped(String typed, boolean expected) throws IOException {
		Files.writeString(folder.resolve("config.yml"), "UUID-Check: " + typed + "\n");

		assertEquals(expected, load().isUuidCheckEnabled());
	}

	@ParameterizedTest
	@ValueSource(strings = { "abc", "", "0", "70000", "-1" })
	void anImpossiblePortDoesNotStopTheServer(String port) throws IOException {
		Files.writeString(folder.resolve("config.yml"), "Webserver-Port: " + port + "\n");

		assertEquals(8080, load().getWebserverPort());
	}

	@Test
	void anUnreadableFileIsNotReplaced() throws IOException {
		ConfigFile config = load();
		String password = config.getPassword();
		Path file = folder.resolve("config.yml");
		Path backup = Files.move(file, folder.resolve("backup"));
		Files.createDirectory(file); // Exists, but nobody can read lines from it

		config.reload();
		assertEquals(password, config.getPassword());
		assertThrows(UncheckedIOException.class, this::load);

		Files.delete(file);
		Files.move(backup, file);
		assertEquals(password, load().getPassword());
	}

	@Test
	void settingsChangedAtTheSameTimeAreAllSaved() {
		ConfigFile config = load();
		for (int i = 0; i < 50; i++) {
			boolean value = i % 2 == 0;
			IntStream.range(0, 3).parallel().forEach(setting -> {
				switch (setting) {
					case 0 -> config.setPrefixSpaceEnabled(value);
					case 1 -> config.setSuffixSpaceEnabled(value);
					default -> config.setRankDecisive(value);
				}
			});
			ConfigFile saved = load();
			assertEquals(List.of(value, value, value),
					List.of(saved.isPrefixSpaceEnabled(), saved.isSuffixSpaceEnabled(), saved.isRankDecisive()));
		}
	}

	@Test
	void aNewFileHasEverySettingOnce() throws IOException {
		load();

		List<String> names = Files.readAllLines(folder.resolve("config.yml")).stream().map(line -> line.split(":")[0]).toList();
		assertEquals(names.stream().distinct().toList(), names);
		assertTrue(names.contains("Suffix-Space"));
		assertFalse(names.contains("Suffix -Space"));
	}
}
