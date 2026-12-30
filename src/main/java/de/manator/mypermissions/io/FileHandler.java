package de.manator.mypermissions.io;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A class used to manage the file writing and reading
 * 
 * @author ManatorDE
 */
public class FileHandler {

	private static final Logger LOGGER = Logger.getLogger("MyPermissions");

	/**
	 * The web interface and the server can save at the same time
	 */
	private static final Object WRITE_LOCK = new Object();

	/**
	 * Replaces the content of a file with one line
	 * @param line The line
	 * @param f The file
	 * @return True if it worked, false if the file is unchanged
	 */
	public static boolean writeLine(String line, File f) {
		return writeLines(List.of(line), f);
	}

	/**
	 * Replaces the content of a file. The new content is written next to the file first, so a crash
	 * or a full disk never leaves a file that is empty or half written.
	 * @param lines The lines
	 * @param f The file
	 * @return True if it worked, false if the file is unchanged
	 */
	public static boolean writeLines(List<String> lines, File f) {
		synchronized (WRITE_LOCK) {
			return write(lines, f);
		}
	}

	private static boolean write(List<String> lines, File f) {
		File temp = new File(f.getPath() + ".tmp");
		try {
			try (Writer writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
				for (String line : lines) {
					writer.write(line);
					writer.write(System.lineSeparator());
				}
			}
			replace(temp, f);
			return true;
		} catch (IOException e) {
			LOGGER.log(Level.SEVERE, "Could not save " + f, e);
			return false;
		}
	}

	private static void replace(File temp, File f) throws IOException {
		Path from;
		Path to;
		try {
			from = temp.toPath();
			to = f.toPath();
		} catch (InvalidPathException e) {
			// The language settings of the system don't support a letter of the name, only File can handle that
			if (!temp.renameTo(f)) {
				throw new IOException("Could not replace " + f, e);
			}
			return;
		}
		if (Files.exists(to)) {
			copyAccess(to, from);
		}
		try {
			Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * Copies who may read and write a file, for example if only the server may read the config.yml
	 */
	private static void copyAccess(Path from, Path to) throws IOException {
		PosixFileAttributeView source = Files.getFileAttributeView(from, PosixFileAttributeView.class);
		PosixFileAttributeView target = Files.getFileAttributeView(to, PosixFileAttributeView.class);
		if (source != null && target != null) {
			target.setPermissions(source.readAttributes().permissions());
		}
	}

	/**
	 * Reads the lines of a file. Whoever saves them again later has to use this method, because
	 * otherwise a file that can't be read for a moment would be replaced by an empty one.
	 * 
	 * @param f The file
	 * @return The lines, empty if the file doesn't exist
	 * @throws IOException If the file exists but can't be read, with a message for the admin
	 */
	public static List<String> readLines(File f) throws IOException {
		if (!f.exists()) {
			return List.of();
		}
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
			List<String> lines = new ArrayList<>();
			for (String line = reader.readLine(); line != null; line = reader.readLine()) {
				lines.add(line);
			}
			return lines;
		} catch (IOException e) {
			throw new IOException("The file " + f.getName() + " can't be read: " + e.getMessage(), e);
		}
	}

	/**
	 * Deletes a file, or a folder with everything in it
	 * @param f The file or folder
	 */
	public static void removeRecursive(File f) {
		if(f.exists() && f.isDirectory()) {
            Objects.requireNonNull(f.listFiles());
            for (File f2 : Objects.requireNonNull(f.listFiles())) {
                removeRecursive(f2);
            }
            f.delete();
		} else if(f.exists()) {
			f.delete();
		}
	}
	
}
