package de.manator.mypermissions.players;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.text.ChatColor;

/**
 * Gives the online players their permissions, prefixes and suffixes. It remembers what every player
 * has, so only real changes reach the server and the clients. Large updates are spread over several ticks.
 * On Folia, every player is updated on the thread of its region instead.
 * 
 * @author ManatorDE
 */
public class PlayerUpdater {

	/**
	 * How long an update may block the server in one tick
	 */
	private static final long TICK_BUDGET = TimeUnit.MILLISECONDS.toNanos(10);

	/**
	 * How a player is shown
	 * @param team The name of the group and its scoreboard team
	 * @param prefix The prefix of the group, never null
	 * @param suffix The suffix of the group, never null
	 * @param name The whole name for the chat and the player list
	 */
	private record Look(String team, String prefix, String suffix, String name) {
	}

	/**
	 * What a player got from MyPermissions
	 */
	private static final class State {
		private final Player player;
		private Permission permission;
		private PermissionAttachment attachment;
		private Look look;

		State(Player player) {
			this.player = player;
		}
	}

	/**
	 * A reference to the Main object of MyPermissions
	 */
	private final Main main;

	/**
	 * Only one thread may add or remove permissions of the server, because Folia doesn't protect the removal
	 */
	private static final Object PERMISSIONS = new Object();

	/**
	 * The state of all online players. Every state is only used on the thread of its player.
	 */
	private final Map<UUID, State> states = new ConcurrentHashMap<>();

	/**
	 * The players that still have to be updated. Only used on the main thread.
	 */
	private final Set<UUID> queue = new LinkedHashSet<>();

	/**
	 * True if an update starts in the next tick, so more requests don't have to start another one
	 */
	private final AtomicBoolean requested = new AtomicBoolean();

	/**
	 * True while an update continues in the next tick
	 */
	private boolean running;

	/**
	 * The constructor of PlayerUpdater
	 * 
	 * @param main A reference to the Main object of MyPermissions
	 */
	public PlayerUpdater(Main main) {
		this.main = main;
	}

	/**
	 * Checks all online players in the next tick and applies what changed. Can be called from any
	 * thread and as often as needed.
	 */
	public void updateAll() {
		if (main.isEnabled() && requested.compareAndSet(false, true)) {
			main.getScheduler().run(this::start);
		}
	}

	private void start() {
		requested.set(false);
		if (main.getScheduler().hasRegions()) {
			Bukkit.getOnlinePlayers().forEach(player -> main.getScheduler().run(player, () -> tryUpdate(player)));
			main.getCore().updateOfflineOps();
			return;
		}
		Bukkit.getOnlinePlayers().forEach(player -> queue.add(player.getUniqueId()));
		if (!running) {
			work();
		}
	}

	private void work() {
		long start = System.nanoTime();
		Iterator<UUID> players = queue.iterator();
		while (players.hasNext() && System.nanoTime() - start < TICK_BUDGET) {
			Player player = Bukkit.getPlayer(players.next());
			players.remove();
			if (player != null) {
				tryUpdate(player);
			}
		}
		running = !queue.isEmpty();
		if (running) {
			main.getScheduler().run(this::work);
		} else {
			main.getCore().updateOfflineOps();
		}
	}

	private void tryUpdate(Player player) {
		try {
			update(player);
		} catch (RuntimeException e) { // The others still have to be updated
			main.getLogger().log(Level.SEVERE, "Failed to update " + player.getName(), e);
		}
	}

	/**
	 * Applies the current permissions, OP, prefix and suffix to a player. Has to be called on the thread of
	 * the player, which is the main thread except on Folia.
	 * 
	 * @param p The player
	 */
	public void update(Player p) {
		PlayerHandler ph = main.getPlayerHandler();
		if (!ph.isKnown(p.getName())
				|| main.getConfigFile().isUuidCheckEnabled() && ph.belongsToOther(p.getUniqueId(), p.getName())
				|| !ph.load(p.getName())) { // The player keeps everything until the database is back
			return;
		}
		State state = states.get(p.getUniqueId());
		if (state == null || state.player != p) { // The player has a new connection
			if (state != null) {
				removePermissions(state);
			}
			state = new State(p);
			states.put(p.getUniqueId(), state);
		}
		List<Group> groups = main.getGroups(p.getName());

		boolean changed = updatePermissions(state, PermissionResolver.resolve(groups, ph.getData(p.getName())));
		main.updateOp(p);
		updateLook(state, getLook(p, groups));
		if (changed) {
			p.updateCommands();
		}
	}

	/**
	 * Puts all permissions into a single one. The server works out all permissions of the player again
	 * for every permission it gets, so hundreds of single ones would be slow.
	 */
	private boolean updatePermissions(State state, Map<String, Boolean> permissions) {
		PluginManager pm = Bukkit.getPluginManager();
		String name = PermissionResolver.PLAYER_PERMISSION + state.player.getUniqueId();
		if (state.permission != null && state.permission == pm.getPermission(name)
				&& List.copyOf(state.permission.getChildren().entrySet()).equals(List.copyOf(permissions.entrySet()))) {
			return false;
		}
		state.permission = new Permission(name, "All permissions of " + state.player.getName(), PermissionDefault.FALSE, permissions);
		synchronized (PERMISSIONS) {
			pm.removePermission(name);
			pm.addPermission(state.permission);
		}
		if (state.attachment == null) {
			state.attachment = state.player.addAttachment(main);
		}
		state.attachment.setPermission(name, true);
		return true;
	}

	/**
	 * Works out how a player is shown
	 * @return The look or null if the player has no group
	 */
	private Look getLook(Player p, List<Group> groups) {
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
		String name = prefix + (!prefix.isEmpty() && main.getConfigFile().isPrefixSpaceEnabled() ? " " : "")
				+ main.getPlayerHandler().getPlayerNameColor(p.getName()) + p.getName() + ChatColor.WHITE
				+ (!suffix.isEmpty() && main.getConfigFile().isSuffixSpaceEnabled() ? " " : "") + suffix;
		return new Look(shown.getName(), prefix, suffix, name);
	}

	private void updateLook(State state, Look look) {
		Player p = state.player;
		if (look == null) {
			removeLook(state);
			return;
		}
		if (look.equals(state.look) && (!hasTeams() || isInTeam(p, look.team()))) {
			return;
		}
		if (hasTeams()) {
			updateTeam(p, look);
		}
		if (state.look == null || !state.look.name().equals(look.name())) {
			p.setCustomName(look.name());
			p.setDisplayName(look.name());
			p.setPlayerListName(look.name());
			p.setCustomNameVisible(true);
		}
		state.look = look;
	}

	/**
	 * Teams show prefix and suffix above the head. On Folia, plugins can't use them, so there they are
	 * only in the chat and the player list.
	 */
	private boolean hasTeams() {
		return !main.getScheduler().hasRegions();
	}

	private static boolean isInTeam(Player p, String name) {
		Team team = Bukkit.getScoreboardManager().getMainScoreboard().getTeam(name);
		return team != null && team.hasEntry(p.getName());
	}

	private static void updateTeam(Player p, Look look) {
		Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
		Team team = scoreboard.getTeam(look.team());
		if (team == null) {
			team = scoreboard.registerNewTeam(look.team());
		}
		// Every call is sent to all players, even if nothing changes
		if (!team.getPrefix().equals(look.prefix())) {
			team.setPrefix(look.prefix());
		}
		if (!team.getSuffix().equals(look.suffix())) {
			team.setSuffix(look.suffix());
		}
		if (!team.hasEntry(p.getName())) {
			team.addEntry(p.getName());
		}
	}

	/**
	 * Shows a player without prefix and suffix again. Names that other plugins gave to players without
	 * a group stay as they are.
	 */
	private void removeLook(State state) {
		if (state.look == null) {
			return;
		}
		Player p = state.player;
		Team team = hasTeams() ? Bukkit.getScoreboardManager().getMainScoreboard().getTeam(state.look.team()) : null;
		if (team != null) {
			team.removeEntry(p.getName());
		}
		p.setCustomName(null);
		p.setCustomNameVisible(false);
		p.setDisplayName(p.getName());
		p.setPlayerListName(null);
		state.look = null;
	}

	private static void removePermissions(State state) {
		if (state.permission == null) {
			return;
		}
		synchronized (PERMISSIONS) {
			Bukkit.getPluginManager().removePermission(state.permission);
		}
		try {
			state.attachment.remove();
		} catch (IllegalArgumentException e) {
			// It belongs to an earlier connection of the player and is already gone
		}
		state.permission = null;
		state.attachment = null;
	}

	/**
	 * Forgets a player that left. The server saves the custom name and the team, so both are removed.
	 * Otherwise a player that loses the group while offline would keep the prefix.
	 * 
	 * @param p The player
	 */
	public void remove(Player p) {
		State state = states.get(p.getUniqueId());
		if (state != null && state.player == p) { // It could already be the next connection
			states.remove(p.getUniqueId());
			removeLook(state);
			removePermissions(state);
		}
	}

	/**
	 * Takes everything away from all players, because the plugin stops
	 */
	public void stop() {
		for (State state : states.values()) {
			removeLook(state);
			removePermissions(state);
		}
		states.clear();
		queue.clear();
	}
}
