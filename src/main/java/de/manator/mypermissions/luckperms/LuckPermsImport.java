package de.manator.mypermissions.luckperms;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.storage.GroupData;

/**
 * Takes groups and players over from LuckPerms. Existing groups stay as they are, existing players
 * keep everything they have.
 * @author ManatorDE
 */
public class LuckPermsImport {

	private static final String ENDING = ".json.gz";

	/**
	 * A reference to the Main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of LuckPermsImport
	 * @param main A reference to the Main object of MyPermissions
	 */
	public LuckPermsImport(Main main) {
		this.main = main;
	}

	/**
	 * Gets all files that /lp export created
	 * @return The files in the folder of LuckPerms or MyPermissions
	 */
	public List<File> getFiles() {
		List<File> files = new ArrayList<>();
		for (File folder : List.of(new File(main.getDataFolder().getAbsoluteFile().getParentFile(), "LuckPerms"), main.getDataFolder())) {
			File[] found = folder.listFiles((dir, name) -> name.endsWith(ENDING));
			if (found != null) {
				files.addAll(List.of(found));
			}
		}
		return files;
	}

	/**
	 * Gets the name of a file without its ending, as it was typed for /lp export
	 * @param file The file
	 * @return The name
	 */
	public static String getName(File file) {
		return file.getName().substring(0, file.getName().length() - ENDING.length());
	}

	/**
	 * Reads a file in the background
	 * @param file The file
	 * @param confirmed True to import everything, false to only show what would happen
	 * @param done Gets the report on the main thread
	 */
	public void run(File file, boolean confirmed, Consumer<List<String>> done) {
		Bukkit.getScheduler().runTaskAsynchronously(main, () -> {
			List<String> report = new ArrayList<>();
			String defaultGroup = null;
			try {
				defaultGroup = run(LuckPermsExport.read(file.toPath(), Instant.now()), confirmed, report);
				report.add(ChatColor.GREEN + (confirmed
						? "Now remove LuckPerms and restart the server, so that both plugins don't work against each other."
						: "Nothing was changed yet. Import it with " + ChatColor.GOLD + "/mp import " + getName(file) + " confirm"));
			} catch (IOException e) {
				report.add(ChatColor.RED + file.getName() + " can't be read: " + e.getMessage());
			}
			if (main.isEnabled()) {
				String name = defaultGroup;
				Bukkit.getScheduler().runTask(main, () -> {
					if (confirmed) {
						if (name != null) {
							main.setDefaultGroup(main.getGroupHandler().getGroup(name));
						}
						main.getConfigs().updateGroups();
						main.reloadPlayers();
					}
					done.accept(report);
				});
			}
		});
	}

	/**
	 * @return The name of the new default group, null if it doesn't change
	 */
	private String run(LuckPermsExport export, boolean confirmed, List<String> report) {
		GroupHandler gh = main.getGroupHandler();
		List<String> notes = new ArrayList<>(export.getNotes());
		List<GroupData> groups = new ArrayList<>();
		for (GroupData group : export.getGroups()) {
			if (gh.getGroup(group.name()) == null && !gh.isBroken(group.name())) {
				groups.add(group);
			} else {
				notes.add("The group " + group.name() + " already exists and stays as it is.");
			}
		}
		Group currentDefault = gh.getDefault();
		boolean newDefault = currentDefault == null
				&& export.getGroups().stream().anyMatch(group -> group.name().equals(LuckPermsExport.DEFAULT_GROUP));
		if (currentDefault != null && !currentDefault.getName().equalsIgnoreCase(LuckPermsExport.DEFAULT_GROUP)) {
			notes.add("The default group is still " + currentDefault.getName() + ".");
		}
		// Everybody gets the default group when they join, so players without anything else don't need files
		boolean sameDefault = newDefault || currentDefault != null && currentDefault.getName().equalsIgnoreCase(LuckPermsExport.DEFAULT_GROUP);
		List<LuckPermsExport.Player> players = export.getPlayers().stream()
				.filter(player -> !isOnlyIn(player.data(), sameDefault)).toList();

		int failed = confirmed ? apply(groups, players, notes) : 0;
		report.add(ChatColor.GREEN + (confirmed ? "Imported " : "This would import ") + ChatColor.GOLD + groups.size() + ChatColor.GREEN
				+ " groups and " + ChatColor.GOLD + (players.size() - failed) + ChatColor.GREEN + " players"
				+ (players.size() < export.getPlayers().size() ? ". The other " + ChatColor.GOLD + (export.getPlayers().size() - players.size())
						+ ChatColor.GREEN + " players only have the default group, they get it when they join" : "") + ".");
		if (failed > 0) {
			report.add(ChatColor.RED + "- " + failed + " players could not be saved! The console shows the reason.");
		}
		export.getSkipped().forEach((reason, count) -> report.add(ChatColor.GRAY + "- Not supported and left out: " + count + " " + reason));
		notes.forEach(note -> report.add(ChatColor.GRAY + "- " + note));
		if (!main.getConfigFile().isRankDecisive()) {
			report.add(ChatColor.GRAY + "- In LuckPerms, the group with the higher weight wins. This server still uses the old rule, "
					+ "use /mp migrate to change that.");
		}
		return confirmed && newDefault ? LuckPermsExport.DEFAULT_GROUP : null;
	}

	private static boolean isOnlyIn(PlayerData data, boolean sameDefault) {
		return data.permissions().isEmpty() && data.negatedPermissions().isEmpty()
				&& (data.groups().isEmpty() || sameDefault && data.groups().equals(List.of(LuckPermsExport.DEFAULT_GROUP)));
	}

	/**
	 * @return How many players could not be saved
	 */
	private int apply(List<GroupData> groups, List<LuckPermsExport.Player> players, List<String> notes) {
		GroupHandler gh = main.getGroupHandler();
		for (GroupData group : groups) {
			if (!main.removeFormerPlayers(group.name()) || !gh.addGroup(group)) {
				notes.add("The group " + group.name() + " could not be saved! The console shows the reason.");
			}
		}
		for (GroupData group : groups) {
			if (group.parent() != null && !gh.setParent(gh.getGroup(group.name()), gh.getGroup(group.parent()))) {
				notes.add("The group " + group.name() + " can't inherit from " + group.parent() + ", because they inherit from each other.");
			}
		}
		int failed = 0;
		for (LuckPermsExport.Player player : players) {
			if (!main.getPlayerHandler().importPlayer(player.uuid(), getExactName(player), player.data())) {
				failed++;
			}
		}
		return failed;
	}

	/**
	 * LuckPerms only saves names in lower case, but the server often knows the right one
	 */
	private static String getExactName(LuckPermsExport.Player player) {
		String name = Bukkit.getOfflinePlayer(player.uuid()).getName();
		return name != null && (player.name() == null || name.equalsIgnoreCase(player.name())) ? name : player.name();
	}
}
