package de.manator.mypermissions.io;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileHandlerTest {

	@TempDir
	Path folder;

	@Test
	void readsTheLinesItWrote() {
		File file = folder.resolve("lines.yml").toFile();

		FileHandler.writeLines(List.of("first", "", "  Third "), file);

		assertEquals(List.of("first", "", "  Third "), FileHandler.getLines(file));
		assertEquals(List.of("FIRST", "", "  THIRD "), FileHandler.getUpperCaseLines(file));
	}

	@Test
	void writeLineReplacesTheContent() {
		File file = folder.resolve("line.yml").toFile();
		FileHandler.writeLines(List.of("old", "content"), file);

		FileHandler.writeLine("new", file);

		assertEquals(List.of("new"), FileHandler.getLines(file));
	}

	@Test
	void refusesZipEntriesOutsideOfTheTarget() throws IOException {
		File target = folder.toFile();

		assertEquals(new File(target, "sub/file.txt"), FileHandler.newFile(target, new ZipEntry("sub/file.txt")));
		assertThrows(IOException.class, () -> FileHandler.newFile(target, new ZipEntry("../evil.txt")));
	}

	@Test
	void removesFoldersWithContent() throws IOException {
		Path root = Files.createDirectories(folder.resolve("root"));
		Files.createDirectories(root.resolve("sub"));
		Files.writeString(root.resolve("sub/file.txt"), "x");
		Path other = Files.writeString(folder.resolve("other.txt"), "x");

		FileHandler.removeRecursive(root.toFile());

		assertFalse(Files.exists(root));
		assertTrue(Files.exists(other));
	}

	@Test
	void aFailedWriteKeepsTheOldContent() throws IOException {
		File file = folder.resolve("data.yml").toFile();
		assertTrue(FileHandler.writeLines(List.of("old"), file));
		Files.createDirectory(folder.resolve("data.yml.tmp")); // the new content can't be written

		assertFalse(FileHandler.writeLines(List.of("new"), file));

		assertEquals(List.of("old"), FileHandler.getLines(file));
	}

	@Test
	void writesLeaveNoOtherFiles() throws IOException {
		File file = folder.resolve("data.yml").toFile();
		FileHandler.writeLines(List.of("first"), file);
		FileHandler.writeLines(List.of("second"), file);

		try (var files = Files.list(folder)) {
			assertEquals(List.of(file.toPath()), files.toList());
		}
	}

	@Test
	void writesKeepWhoMayReadTheFile() throws IOException {
		assumeTrue(Files.getFileStore(folder).supportsFileAttributeView("posix"));
		Path file = Files.writeString(folder.resolve("config.yml"), "secret");
		Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));

		FileHandler.writeLine("other", file.toFile());

		assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
	}
}
