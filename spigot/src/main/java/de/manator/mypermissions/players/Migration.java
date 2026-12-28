package de.manator.mypermissions.players;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.text.ChatColor;

/**
 * Brings a server from an older version to the rules of version 2.0.0: the higher rank wins if groups
 * disagree, and all files are bound to UUIDs. Nothing changes before somebody confirms it.
 * @author ManatorDE
 */
public class Migration {

	/**
	 * How many players are listed with their changes
	 */
	private static final int MAX_LISTED = 10;

	/**
	 * A reference to the Main object of MyPermissions
	 */
	private final Main main;

	/**
	 * The constructor of Migration
	 * @param main A reference to the Main object of MyPermissions
	 */
	public Migration(Main main) {
		this.main = main;
	}

	/**
	 * Looks for changes in the background
	 * @param confirmed True if the changes should also be applied
	 * @param done Gets the report on the main thread
	 */
	public void run(boolean confirmed, Consumer<List<String>> done) {
		Bukkit.getScheduler().runTaskAsynchronously(main, () -> {
			List<String> report = new ArrayList<>();
			boolean ranks = checkRanks(report);
			boolean uuids = checkUuids(report, confirmed);
			if (!main.isEnabled()) {
				return;
			}
			Bukkit.getScheduler().runTask(main, () -> {
				if (!ranks && !uuids) {
					report.add(ChatColor.GREEN + "Nothing to do, this server already uses the rules of version 2.0.0.");
				} else if (confirmed) {
					main.getConfigFile().setRankDecisive(true);
					main.reloadPlayers();
					report.add(ChatColor.GREEN + "The migration is finished.");
				} else {
					report.add(ChatColor.GREEN + "Nothing was changed yet. Make a backup of the folder plugins/MyPermissions and apply it with "
							+ ChatColor.GOLD + "/mp migrate confirm");
				}
				done.accept(report);
			});
		});
	}

	/**
	 * Lists the permissions that change because the higher rank wins
	 * @return False if the server already uses this rule
	 */
	private boolean checkRanks(List<String> report) {
		if (main.getConfigFile().isRankDecisive()) {
			return false;
		}
		Map<String, Map<String, Boolean>> changes = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (String player : main.getPlayerHandler().getPlayers()) {
			if (main.getPlayerHandler().getGroups(player).size() > 1) {
				Map<String, Boolean> changed = getChanges(player);
				if (!changed.isEmpty()) {
					changes.put(player, changed);
				}
			}
		}
		report.add(ChatColor.GREEN + "Higher rank wins: this changes permissions of " + ChatColor.GOLD + changes.size()
				+ ChatColor.GREEN + " players.");
		changes.entrySet().stream().limit(MAX_LISTED).forEach(entry -> report.add(ChatColor.GRAY + "- " + entry.getKey() + ": "
				+ String.join(", ", entry.getValue().entrySet().stream()
						.map(change -> (change.getValue() ? "gets " : "loses ") + change.getKey()).toList())));
		if (changes.size() > MAX_LISTED) {
			report.add(ChatColor.GRAY + "- and " + (changes.size() - MAX_LISTED) + " more");
		}
		return true;
	}

	private Map<String, Boolean> getChanges(String player) {
		PlayerData data = main.getPlayerHandler().getData(player);
		Map<String, Boolean> before = PermissionResolver.resolve(main.getGroups(player, false), data);
		Map<String, Boolean> changed = new LinkedHashMap<>(PermissionResolver.resolve(main.getGroups(player, true), data));
		changed.entrySet().removeAll(before.entrySet());
		return changed;
	}

	/**
	 * Binds all files without a UUID to the players that the server knows
	 * @return False if there is nothing to bind
	 */
	private boolean checkUuids(List<String> report, boolean confirmed) {
		Set<String> unbound = main.getPlayerHandler().getUnboundPlayers();
		if (!main.getConfigFile().isUuidCheckEnabled() || unbound.isEmpty()) {
			return false;
		}
		Map<String, UUID> found = new HashMap<>();
		Set<String> ambiguous = new HashSet<>();
		for (OfflinePlayer player : Bukkit.getOfflinePlayers()) {
			String name = player.getName();
			if (name != null && unbound.contains(name) && found.put(name, player.getUniqueId()) != null) {
				ambiguous.add(name); // Several players had this name, only a join shows who has it now
			}
		}
		found.keySet().removeAll(ambiguous);
		if (confirmed) {
			found.forEach((name, uuid) -> main.getPlayerHandler().bind(uuid, name));
		}
		report.add(ChatColor.GREEN + "UUIDs: " + ChatColor.GOLD + found.size() + ChatColor.GREEN + (confirmed ? " players were" : " players can be")
				+ " bound to their UUID now, " + ChatColor.GOLD + (unbound.size() - found.size()) + ChatColor.GREEN
				+ " more when they join.");
		return !found.isEmpty();
	}
}
