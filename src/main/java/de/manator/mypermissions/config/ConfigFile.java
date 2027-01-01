package de.manator.mypermissions.config;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

import de.manator.mypermissions.io.FileHandler;

/**
 * A class used to controll the config file(s) of MyPermissions
 * @author ManatorDE
 *
 */
public class ConfigFile {
	
	private static final Logger LOGGER = Logger.getLogger("MyPermissions");
	
	/**
	 * The config file
	 */
	private final File config;
	
	/**
	 * The lines of the config file. The settings are needed for every update of a player, so the file isn't read each time.
	 */
	private volatile List<String> lines = List.of();
	
	/**
	 * True if the default password was replaced during this start
	 */
	private boolean passwordGenerated = false;
	
	/**
	 * The constructor of ConfigFile
	 * @param dataFolder The data folder of MyPermissions
	 * @param name The name of the config file
	 */
	public ConfigFile(File dataFolder, String name) {
		this.config = new File(dataFolder.getAbsolutePath() + "/" + name);
		boolean newServer = !config.exists();
		if(!config.exists()) {
			try {
				config.createNewFile();
				setEssentialsDisplayNameDisabled(true);
				setField("Web-Username", "admin");
				setField("Webserver-Port", "8080");
				setField("Webserver-Enabled", "false");
				setField("Prefix-Space", "false");
				setField("Suffix-Space", "false");
			} catch (IOException e) {
				e.printStackTrace();
			}
		} else {
			try {
				lines = List.copyOf(FileHandler.readLines(config));
			} catch (IOException e) {
				// With default values, the missing settings below would replace the whole file
				throw new UncheckedIOException(e);
			}
		}
		if(getStringField("Web-Username") == null) {
            setField("Web-Username", "admin");
        }
        String password = getStringField("Web-Password");
        if(password == null || password.isBlank() || password.equals("admin")) {
            setField("Web-Password", generatePassword());
            passwordGenerated = true;
        }
        if(getStringField("Webserver-Port") == null) {
            setField("Webserver-Port", "8080");
        }
        addIfMissing("Web-Trusted-Proxies", "");
        if(getStringField("Webserver-Enabled") == null) {
            setField("Webserver-Enabled", "false");
        }
        if(getStringField("essentials-displayname-disabled") == null) {
            setField("essentials-displayname-disabled", false);
        }
        if(getStringField("Prefix-Space") == null) {
            setField("Prefix-Space", "false");
        }
        addDatabaseSettings();
        if(getStringField("Rank-Decides") == null) {
            // Permissions of existing servers must not change until somebody runs /mp migrate
            setField("Rank-Decides", newServer);
        }
        if(getStringField("UUID-Check") == null) {
            setField("UUID-Check", "true");
        }
        if(getStringField("Suffix-Space") == null) {
            setField("Suffix-Space", "false");
        }
	}
	
	private void addDatabaseSettings() {
		addIfMissing("Storage", "files");
		addIfMissing("Database-Host", "localhost:3306");
		addIfMissing("Database-Name", "minecraft");
		addIfMissing("Database-User", "root");
		addIfMissing("Database-Password", "");
	}
	
	private void addIfMissing(String field, String value) {
		if (getStringField(field) == null) {
			setField(field, value);
		}
	}
	
	/**
	 * A method used to set the boolean field "essentails-displayname-disabled" in the config file
	 * @param disabled The boolean value the field will be set to
	 */
	public void setEssentialsDisplayNameDisabled(boolean disabled) {
		setField("essentials-displayname-disabled", disabled);
	}
	
	/**
	 * Gets the value of the field "essentails-displayname-disabled"
	 * @return The boolean value of this field
	 */
	public boolean getEssentialsDisplayNameDisabled() {
		return getField("essentials-displayname-disabled");
	}
	
	private void setField(String field, boolean state) {
		setField(field, Boolean.toString(state));
	}
	
	/**
	 * Sets a field and keeps all others. The web interface and the server can do that at the same time.
	 * @param field The fields name
	 * @param state The value
	 */
	private synchronized void setField(String field, String state) {
		LinkedList<String> lines = getLines();
		int index = 0;
		while (index < lines.size() && !lines.get(index).startsWith(field + ":")) {
			index++;
		}
		if (index == lines.size()) {
			lines.add("");
		}
		lines.set(index, field + ": " + state);
		writeLines(lines);
	}
	
	/**
	 * Gets the boolean value of a field
	 * @param field The name of the field
	 * @return True if the value is true, in upper or lower case. False if it is anything else or missing.
	 */
	private boolean getField(String field) {
		return Boolean.parseBoolean(getStringField(field));
	}
	
	/**
	 * Gets the String value of a field
	 * @param field The name of the field
	 * @return The String value of that field
	 */
	private String getStringField(String field) {
		for (String line : lines) {
			if (line.startsWith(field + ":")) {
				return line.substring(field.length() + 1).trim();
			}
		}
		return null;
	}
	
	/**
	 * Gets the lines of the config file
	 * @return A LinkedList wit all lines of this config file as Strings 
	 */
	private LinkedList<String> getLines() {
		return new LinkedList<>(lines);
	}

	/**
	 * Reads the file again. If that isn't possible, all settings stay as they are.
	 */
	public final synchronized void reload() {
		try {
			lines = List.copyOf(FileHandler.readLines(config));
		} catch (IOException e) {
			LOGGER.log(Level.SEVERE, "The settings stay as they were. {0}", e.getMessage());
			return;
		}
		addDatabaseSettings(); // Somebody could have deleted single lines
	}
	
	/**
	 * Writes the lines from the list into the config file
	 * @param lines The LinkedList containing the lines
	 */
	private void writeLines(LinkedList<String> lines) {
		FileHandler.writeLines(lines, config);
		this.lines = List.copyOf(lines);
	}

	/**
	 * Generates a random password for the web interface
	 * @return The new password
	 */
	private static String generatePassword() {
		byte[] bytes = new byte[18];
		new SecureRandom().nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}
	
	/**
	 * Checks if a new web password was generated during this start
	 * @return True if there was no password or only the old default password
	 */
	public boolean isPasswordGenerated() {
		return passwordGenerated;
	}
	
	public String getPassword() {
		return getStringField("Web-Password");
	}
	
	public String getUsername() {
		return getStringField("Web-Username");
	}

    /**
     * Gets the port of the web interface
     * @return The port, 8080 if the config file has none that is possible
     */
    public int getWebserverPort() {
        String port = getStringField("Webserver-Port");
        try {
            int number = Integer.parseInt(Objects.requireNonNullElse(port, ""));
            if (number > 0 && number <= 65535) {
                return number;
            }
        } catch (NumberFormatException e) {
            // Handled like a number that is too large
        }
        LOGGER.log(Level.WARNING, "The Webserver-Port \"{0}\" in the config.yml is not possible, so it is 8080.", port);
        return 8080;
    }
    
    /**
     * Gets the reverse proxies that may tell for whom they send a request to the web interface
     * @return IP addresses separated by commas, empty if there are none
     */
    public String getTrustedProxies() {
        return Objects.requireNonNullElse(getStringField("Web-Trusted-Proxies"), "");
    }
    
    public boolean isWebServerEnabled() {
        return getField("Webserver-Enabled");
    }
    
    public boolean isPrefixSpaceEnabled() {
        return getField("Prefix-Space");
    }
	
    public void setPrefixSpaceEnabled(boolean enabled) {
        setField("Prefix-Space", enabled);
    }
    
    public boolean isSuffixSpaceEnabled() {
        return getField("Suffix-Space");
    }
    
    public void setSuffixSpaceEnabled(boolean enabled) {
        setField("Suffix-Space", enabled);
    }

    /**
     * Checks if the files of a player belong to the UUID instead of the name
     * @return False if everybody with the same name should get the same files
     */
    public boolean isUuidCheckEnabled() {
        return getField("UUID-Check");
    }

    /**
     * Checks which group wins if two groups disagree about a permission
     * @return True if it is the one with the higher rank, false if it is the last one of the player, like before version 2.0.0
     */
    public boolean isRankDecisive() {
        return getField("Rank-Decides");
    }

    public void setRankDecisive(boolean decisive) {
        setField("Rank-Decides", decisive);
    }

    /**
     * Checks where groups and players are saved
     * @return True for the database, false for files
     */
    public boolean isDatabaseEnabled() {
        return "database".equalsIgnoreCase(getStringField("Storage"));
    }

    public void setDatabaseEnabled(boolean enabled) {
        setField("Storage", enabled ? "database" : "files");
    }

    /**
     * Gets the address of the database
     * @return For example "jdbc:mariadb://localhost:3306/minecraft"
     */
    public String getDatabaseUrl() {
        return "jdbc:mariadb://" + getStringField("Database-Host") + "/" + getStringField("Database-Name");
    }

    public String getDatabaseUser() {
        return getStringField("Database-User");
    }

    public String getDatabasePassword() {
        return getStringField("Database-Password");
    }

}
