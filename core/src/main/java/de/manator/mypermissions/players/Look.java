package de.manator.mypermissions.players;

import java.util.List;
import java.util.Objects;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.text.ChatColor;

/**
 * How a player is shown
 * @param team The name of the group and its scoreboard team
 * @param prefix The prefix of the group, never null
 * @param suffix The suffix of the group, never null
 * @param name The whole name for the chat and the player list
 * @author ManatorDE
 */
public record Look(String team, String prefix, String suffix, String name) {

	/**
	 * Works out how a player is shown. The group with the highest rank decides.
	 * @param core The groups, players and settings
	 * @param player The name of the player
	 * @param groups The groups of the player
	 * @return The look or null if the player has no group
	 */
	public static Look of(MyPermissions core, String player, List<Group> groups) {
		Group shown = null;
		for (Group g : groups) {
			if (shown == null || shown.getRank() < g.getRank()) {
				shown = g;
			}
		}
		if (shown == null) {
			return null;
		}
		String prefix = Objects.requireNonNullElse(shown.getShownPrefix(), "");
		String suffix = Objects.requireNonNullElse(shown.getShownSuffix(), "");
		String name = prefix + (!prefix.isEmpty() && core.getConfigFile().isPrefixSpaceEnabled() ? " " : "")
				+ core.getPlayerHandler().getPlayerNameColor(player) + player + ChatColor.WHITE
				+ (!suffix.isEmpty() && core.getConfigFile().isSuffixSpaceEnabled() ? " " : "") + suffix;
		return new Look(shown.getName(), prefix, suffix, name);
	}
}
