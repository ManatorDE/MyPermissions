package de.manator.mypermissions.fabric;

import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.players.Look;
import de.manator.mypermissions.players.PermissionResolver;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Gives the online players their permissions, prefixes and suffixes. It remembers what every player
 * has, so only real changes reach the clients. Large updates are spread over several ticks.
 * @author ManatorDE
 */
class PlayerUpdater {

	/**
	 * How long an update may block the server in one tick
	 */
	private static final long TICK_BUDGET = TimeUnit.MILLISECONDS.toNanos(10);

	/**
	 * What a player has from MyPermissions. Only the main thread changes it, but every thread can ask for it.
	 */
	private static final class State {
		/** Null until the player is in the world */
		private ServerPlayer player;
		private volatile Map<String, Boolean> permissions = Map.of();
		private Look look;
		private volatile Component name;
		private String team;
	}

	private final FabricPlatform platform;
	private final MyPermissions core;
	private final Map<UUID, State> states = new ConcurrentHashMap<>();

	/**
	 * The players that still have to be updated. Only used on the main thread.
	 */
	private final Set<UUID> queue = new LinkedHashSet<>();

	/**
	 * True if an update is about to start, so more requests don't have to start another one
	 */
	private final AtomicBoolean requested = new AtomicBoolean();

	/**
	 * True while an update continues in the next tick
	 */
	private boolean running;

	PlayerUpdater(FabricPlatform platform, MyPermissions core) {
		this.platform = platform;
		this.core = core;
	}

	/**
	 * Gets the permissions of a player
	 * @param player The UUID
	 * @return The permissions in lower case, false if they are negated. Null if the player isn't on the server.
	 */
	Map<String, Boolean> getPermissions(UUID player) {
		State state = states.get(player);
		return state == null ? null : state.permissions;
	}

	/**
	 * Gets how a player is called in the chat and in the player list
	 * @param player The UUID
	 * @return The name with prefix and suffix, null if MyPermissions doesn't change it
	 */
	Component getDisplayName(UUID player) {
		State state = states.get(player);
		return state == null ? null : state.name;
	}

	/**
	 * Checks all online players in the next tick and applies what changed. Can be called from any thread
	 * and as often as needed.
	 */
	void updateAll() {
		if (requested.compareAndSet(false, true)) {
			platform.runOnMainThread(() -> {
				requested.set(false);
				states.forEach((uuid, state) -> queue.add(uuid));
				if (!running) {
					work();
				}
			});
		}
	}

	/**
	 * Checks a player in the next tick. Can be called from any thread.
	 * @param name The name of the player
	 */
	void update(String name) {
		platform.runOnMainThread(() -> {
			ServerPlayer player = platform.getServer().getPlayerList().getPlayerByName(name);
			if (player != null) {
				tryUpdate(player);
			}
		});
	}

	private void work() {
		long start = System.nanoTime();
		Iterator<UUID> players = queue.iterator();
		while (players.hasNext() && System.nanoTime() - start < TICK_BUDGET) {
			State state = states.get(players.next());
			players.remove();
			if (state != null && state.player != null) {
				tryUpdate(state.player);
			}
		}
		running = !queue.isEmpty();
		if (running) {
			platform.runLater(this::work, 1);
		} else {
			core.updateOfflineOps();
		}
	}

	private void tryUpdate(ServerPlayer player) {
		try {
			update(player);
		} catch (RuntimeException e) { // The others still have to be updated
			platform.getLogger().log(Level.SEVERE, "Failed to update " + player.nameAndId().name(), e);
		}
	}

	/**
	 * Works out what a player gets before the player is in the world, so everything is right from the start
	 * @param id The player
	 */
	void prepare(NameAndId id) {
		State state = new State();
		if (core.canApply(id.id(), id.name())) {
			List<Group> groups = core.getGroups(id.name());
			state.permissions = resolve(id, groups);
			Look look = Look.of(core, id.name(), groups);
			state.name = look == null ? null : Texts.parse(look.name());
		}
		states.put(id.id(), state);
	}

	/**
	 * Applies everything to a player who just came into the world
	 * @param player The player
	 */
	void join(ServerPlayer player) {
		states.computeIfAbsent(player.getUUID(), uuid -> new State()).player = player;
		tryUpdate(player);
	}

	private Map<String, Boolean> resolve(NameAndId id, List<Group> groups) {
		return PermissionResolver.resolve(groups, core.getPlayerHandler().getData(id.name()));
	}

	private void update(ServerPlayer player) {
		NameAndId id = player.nameAndId();
		State state = states.get(id.id());
		if (state == null || state.player != player || !core.canApply(id.id(), id.name())) {
			return;
		}
		List<Group> groups = core.getGroups(id.name());
		Map<String, Boolean> permissions = resolve(id, groups);
		boolean changed = !permissions.equals(state.permissions);
		state.permissions = permissions;
		core.updateOp(new FabricPlayer(platform, id));
		updateLook(state, Look.of(core, id.name(), groups));
		if (changed) {
			// The client only shows the commands that the player can use
			platform.getServer().getCommands().sendCommands(player);
		}
	}

	private void updateLook(State state, Look look) {
		String player = state.player.nameAndId().name();
		Scoreboard scoreboard = platform.getServer().getScoreboard();
		if (look == null) {
			removeTeam(state);
		} else {
			PlayerTeam current = scoreboard.getPlayersTeam(player);
			if (!look.equals(state.look) || current == null || !current.getName().equals(look.team())) {
				updateTeam(scoreboard, player, look);
				state.team = look.team();
			}
		}
		state.look = look;
		Component name = look == null ? null : Texts.parse(look.name());
		if (name == null ? state.name != null : !name.equals(state.name)) {
			state.name = name;
			platform.getServer().getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
					EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME), List.of(state.player)));
		}
	}

	private static void updateTeam(Scoreboard scoreboard, String player, Look look) {
		PlayerTeam team = scoreboard.getPlayerTeam(look.team());
		if (team == null) {
			team = scoreboard.addPlayerTeam(look.team());
		}
		// Every change is sent to all players, even if the value is the same
		Component prefix = Texts.parse(look.prefix());
		if (!team.getPlayerPrefix().equals(prefix)) {
			team.setPlayerPrefix(prefix);
		}
		Component suffix = Texts.parse(look.suffix());
		if (!team.getPlayerSuffix().equals(suffix)) {
			team.setPlayerSuffix(suffix);
		}
		if (scoreboard.getPlayersTeam(player) != team) {
			scoreboard.addPlayerToTeam(player, team);
		}
	}

	/** Teams that something else gave to the player stay */
	private void removeTeam(State state) {
		if (state.team == null) {
			return;
		}
		String player = state.player.nameAndId().name();
		Scoreboard scoreboard = platform.getServer().getScoreboard();
		PlayerTeam team = scoreboard.getPlayersTeam(player);
		if (team != null && team.getName().equals(state.team)) {
			scoreboard.removePlayerFromTeam(player, team);
		}
		state.team = null;
	}

	/**
	 * Forgets a player who left. The world saves the team, so it is removed. Otherwise a player who loses
	 * the group while offline would keep the prefix.
	 * @param id The UUID of the player
	 * @param player The player, null if the login ended before the player was in the world
	 */
	void leave(UUID id, ServerPlayer player) {
		State state = states.get(id);
		if (state != null && state.player == player) { // It could already be the next connection
			if (player != null) {
				removeTeam(state);
			}
			states.remove(id);
		}
	}

	/**
	 * Removes the team of a group
	 * @param group The name of the group
	 */
	void removeTeam(String group) {
		Scoreboard scoreboard = platform.getServer().getScoreboard();
		PlayerTeam team = scoreboard.getPlayerTeam(group);
		if (team != null) {
			scoreboard.removePlayerTeam(team);
		}
	}

	/**
	 * Removes all teams before the world is saved the last time
	 */
	void stop() {
		core.getGroupHandler().getGroups().forEach(group -> removeTeam(group.getName()));
		queue.clear();
	}
}
