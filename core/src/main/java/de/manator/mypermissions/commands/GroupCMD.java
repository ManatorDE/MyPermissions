package de.manator.mypermissions.commands;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.platform.CommandSource;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.text.ChatColor;

/**
 * The group command
 * @author ManatorDE
 */
public class GroupCMD extends SubCommands {

	/**
	 * A menu in the game to configure groups
	 */
	@FunctionalInterface
	public interface Menu {
		/**
		 * Shows the menu to a player
		 * @param player The player who typed the command
		 * @param group The group
		 */
		void open(CommandSource player, Group group);
	}

	private static final Argument<String> NEW_GROUP = new Argument<>("group", text -> text, before -> List.of("<group>"));
	private static final Argument<String> PREFIX = Arguments.text("prefix");
	private static final Argument<String> SUFFIX = Arguments.text("suffix");

	/**
	 * A reference to the GroupHandler object of MyPermissions
	 */
	private final GroupHandler gh;

	/**
	 * A reference to the PlayerHandler object of MyPermissions
	 */
	private final PlayerHandler ph;

	private final Menu menu;

	private final Argument<Group> group;
	private final Argument<Group> source;
	private final Argument<Group> parent;
	private final Argument<Group> newGroupOfPlayer;
	private final Argument<Group> groupOfPlayer;
	private final Argument<String> player;
	private final Argument<String> granted;
	private final Argument<String> negated;

	/**
	 * The constructor of GroupCMD
	 * @param core The groups, players and settings
	 * @param menu The menu of the groups, null if this kind of server has none
	 */
	public GroupCMD(MyPermissions core, Menu menu) {
		super(core, "group");
		this.menu = menu;
		gh = core.getGroupHandler();
		ph = core.getPlayerHandler();
		group = arguments.group;
		player = arguments.player;
		source = arguments.group("group to copy", before -> arguments.groupNames());
		parent = arguments.group("parent", before -> arguments.groupNames());
		newGroupOfPlayer = arguments.group("group",
				before -> arguments.groupNames().stream().filter(name -> !groupsOf(before).contains(name)).toList());
		groupOfPlayer = arguments.group("group", this::groupsOf);
		granted = Arguments.permissionOf(ofGroup(Group::getPermissions));
		negated = Arguments.permissionOf(ofGroup(Group::getNegatedPermissions));

		add("create", "Creates a group, optionally with the permissions and rank of another one", 1, this::create, NEW_GROUP, source);
		add("delete", "Deletes a group", this::delete, group);
		if (menu != null) {
			add("config", "Opens the menu of a group", this::config, group);
		}
		add("add", "Adds a permission", this::addPermission, group, arguments.permission);
		add("remove", "Removes a permission", this::removePermission, group, granted);
		add("negate", "Forbids a permission", this::negate, group, arguments.permission);
		add("removenegation", "Removes a negated permission", this::removeNegation, group, negated);
		add("addplayer", "Adds a player to a group, optionally only for some time", 2, this::addPlayer, player, newGroupOfPlayer, Arguments.DURATION);
		add("removeplayer", "Removes a player from a group", this::removePlayer, player, groupOfPlayer);
		add("getplayers", "Lists the players of a group", this::getPlayers, group);
		add("getgroups", "Lists the groups of a player", this::getGroups, player);
		add("setdefault", "Sets the group for all players", this::setDefault, group);
		add("getdefault", "Shows the default group", this::getDefault);
		add("setprefix", "Sets the prefix", in -> setPrefix(in, in.get(PREFIX)), group, PREFIX);
		add("getprefix", "Shows the prefix", in -> show(in, "prefix", in.get(group).getPrefix()), group);
		add("deleteprefix", "Deletes the prefix", in -> {
			check(gh.deletePrefix(in.get(group)));
			CMD.success(in.sender(), "The prefix of the group %s was deleted!", in.get(group).getName());
		}, group);
		add("setsuffix", "Sets the suffix", in -> setSuffix(in, in.get(SUFFIX)), group, SUFFIX);
		add("getsuffix", "Shows the suffix", in -> show(in, "suffix", in.get(group).getSuffix()), group);
		add("deletesuffix", "Deletes the suffix", in -> {
			check(gh.deleteSuffix(in.get(group)));
			CMD.success(in.sender(), "The suffix of the group %s was deleted!", in.get(group).getName());
		}, group);
		add("setparent", "Lets a group inherit everything from another one, except rank and OP", this::setParent, group, parent);
		add("removeparent", "Stops a group from inheriting", this::removeParent, group);
		add("info", "Shows all settings of a group", this::info, group);
		add("setrank", "Sets the rank, higher numbers are more important", this::setRank, group, Arguments.NUMBER);
		add("setop", "Gives OP to all players of a group or takes it away", this::setOp, group, Arguments.BOOLEAN);
	}

	private List<String> groupsOf(List<String> before) {
		String name = ph.findPlayer(before.getFirst());
		return name == null ? List.of() : ph.getGroups(name);
	}

	private Function<List<String>, Collection<String>> ofGroup(Function<Group, List<String>> permissions) {
		return before -> {
			Group g = gh.getGroup(before.getFirst());
			return g == null ? List.of() : permissions.apply(g);
		};
	}

	private void create(Input in) throws CommandFailedException {
		String name = in.get(NEW_GROUP);
		if (!GroupHandler.isValidName(name)) {
			throw new CommandFailedException("The group name may only contain letters, digits, _ and -!");
		}
		if (gh.getGroup(name) != null) {
			throw new CommandFailedException("The group already exists!");
		}
		check(in.get(source) == null ? gh.addGroup(name) : gh.addGroup(name, in.get(source)));
		CMD.success(in.sender(), "The group %s was created!", name);
		int players = ph.getPlayers(gh.getGroup(name)).size();
		if (players > 0) {
			CMD.error(in.sender(), "Players who were in a deleted group with this name are in the new one now: %s. Use %s to see them.",
					players, core.command("group getplayers " + name));
		}
		core.getPlatform().groupsChanged();
	}

	private void delete(Input in) throws CommandFailedException {
		Group g = in.get(group);
		List<Group> children = gh.getChildren(g);
		check(gh.deleteGroup(g));
		core.groupDeleted(g);
		CMD.success(in.sender(), "The group %s was deleted!", g.getName());
		if (!children.isEmpty()) {
			CMD.error(in.sender(), "These groups no longer inherit from it: %s", String.join(", ", children.stream().map(Group::getName).toList()));
		}
	}

	private void config(Input in) throws CommandFailedException {
		if (!in.sender().isPlayer()) {
			throw new CommandFailedException("Only players can open the menu!");
		}
		menu.open(in.sender(), in.get(group));
	}

	private void addPermission(Input in) throws CommandFailedException {
		Group g = in.get(group);
		String permission = in.get(arguments.permission);
		if (g.getPermissions().contains(permission)) {
			throw new CommandFailedException("The group %s already has the permission %s!", g.getName(), permission);
		}
		check(gh.addPermission(g, permission));
		CMD.success(in.sender(), "The permission %s was added to the group %s!", permission, g.getName());
		if (g.getNegatedPermissions().contains(permission)) {
			CMD.error(in.sender(), "It has no effect yet, because it is also negated. Use %s to change that.",
					core.command("group removenegation " + g.getName() + " " + permission));
		}
	}

	private void removePermission(Input in) throws CommandFailedException {
		Group g = in.get(group);
		String permission = in.get(granted);
		if (!g.getPermissions().contains(permission)) {
			throw new CommandFailedException("The group %s doesn't have the permission %s!", g.getName(), permission);
		}
		check(gh.removePermission(g, permission));
		CMD.success(in.sender(), "The permission %s was removed from the group %s!", permission, g.getName());
	}

	private void negate(Input in) throws CommandFailedException {
		Group g = in.get(group);
		String permission = in.get(arguments.permission);
		if (g.getNegatedPermissions().contains(permission)) {
			throw new CommandFailedException("The permission %s is already negated for the group %s!", permission, g.getName());
		}
		check(gh.negatePermission(g, permission));
		CMD.success(in.sender(), "The negated permission %s was added to the group %s!", permission, g.getName());
	}

	private void removeNegation(Input in) throws CommandFailedException {
		Group g = in.get(group);
		String permission = in.get(negated);
		if (!g.getNegatedPermissions().contains(permission)) {
			throw new CommandFailedException("The permission %s isn't negated for the group %s!", permission, g.getName());
		}
		check(gh.removeNegatedPermission(g, permission));
		CMD.success(in.sender(), "The negated permission %s was removed from the group %s!", permission, g.getName());
	}

	private void addPlayer(Input in) throws CommandFailedException {
		Group g = in.get(newGroupOfPlayer);
		String name = in.get(player);
		String end = give(in, name, Kind.GROUP, g.getName());
		CMD.success(in.sender(), "Added %s to the group %s!" + end, name, g.getName());
	}

	private void removePlayer(Input in) throws CommandFailedException {
		Group g = in.get(groupOfPlayer);
		String name = in.get(player);
		if (!ph.isInGroup(name, g)) {
			throw new CommandFailedException("%s isn't in the group %s!", name, g.getName());
		}
		check(ph.removeGroup(g, name));
		CMD.success(in.sender(), "Removed %s from the group %s!", name, g.getName());
		if (g.equals(gh.getDefault()) && !ph.isExcluded(name)) {
			CMD.error(in.sender(), "This is the default group, so %s gets it again at the next join. Use %s to prevent that.", name,
					core.command("excludefromdefault " + name + " true"));
		}
	}

	private void getPlayers(Input in) {
		Group g = in.get(group);
		List<String> players = ph.getPlayers(g);
		if (players.isEmpty()) {
			CMD.success(in.sender(), "The group %s has no players.", g.getName());
			return;
		}
		CMD.success(in.sender(), "The group contains these players:");
		players.forEach(name -> CMD.sendMessage(in.sender(), "-" + name));
	}

	private void getGroups(Input in) {
		String name = in.get(player);
		List<String> groups = ph.getGroups(name);
		if (groups.isEmpty()) {
			CMD.success(in.sender(), "The player %s is in no group.", name);
			return;
		}
		CMD.success(in.sender(), "The player %s is in these groups:", name);
		PlayerData data = ph.getData(name);
		groups.forEach(g -> CMD.sendMessage(in.sender(), "-" + g + Arguments.describeEnd(data.getExpiry(Kind.GROUP, g))));
	}

	private void setDefault(Input in) throws CommandFailedException {
		Group g = in.get(group);
		check(core.setDefaultGroup(g));
		CMD.success(in.sender(), "The group %s was set as default group!", g.getName());
	}

	private void getDefault(Input in) throws CommandFailedException {
		Group g = gh.getDefault();
		if (g == null) {
			throw new CommandFailedException("There is no default group!");
		}
		CMD.success(in.sender(), "The default group is: %s", g.getName());
	}

	private void setPrefix(Input in, String prefix) throws CommandFailedException {
		check(gh.setPrefix(in.get(group), prefix));
		CMD.sendMessage(in.sender(), CMD.highlight(ChatColor.GREEN, "The prefix of the group %s was set to ", in.get(group).getName())
				+ ChatColor.RESET + prefix);
	}

	private void setSuffix(Input in, String suffix) throws CommandFailedException {
		check(gh.setSuffix(in.get(group), suffix));
		CMD.sendMessage(in.sender(), CMD.highlight(ChatColor.GREEN, "The suffix of the group %s was set to ", in.get(group).getName())
				+ ChatColor.RESET + suffix);
	}

	private void show(Input in, String setting, String value) throws CommandFailedException {
		if (value == null) {
			throw new CommandFailedException("The group %s has no " + setting + "!", in.get(group).getName());
		}
		CMD.sendMessage(in.sender(), CMD.highlight(ChatColor.GREEN, "The " + setting + " of the group %s is: ", in.get(group).getName())
				+ ChatColor.RESET + value);
	}

	private void setParent(Input in) throws CommandFailedException {
		Group g = in.get(group);
		Group other = in.get(parent);
		if (g == other) {
			throw new CommandFailedException("A group can't inherit from itself!");
		}
		if (other.getLineage().contains(g)) {
			throw new CommandFailedException("%s already inherits from %s, so it can't be the other way round!", other.getName(), g.getName());
		}
		check(gh.setParent(g, other));
		CMD.success(in.sender(), "The group %s inherits from %s now!", g.getName(), other.getName());
	}

	private void removeParent(Input in) throws CommandFailedException {
		Group g = in.get(group);
		if (g.getParent() == null) {
			throw new CommandFailedException("The group %s doesn't inherit from another group!", g.getName());
		}
		check(gh.setParent(g, null));
		CMD.success(in.sender(), "The group %s no longer inherits from another group!", g.getName());
	}

	private void info(Input in) {
		Group g = in.get(group);
		CMD.success(in.sender(), "The group %s:", g.getName());
		List<String> ancestors = g.getLineage().reversed().stream().skip(1).map(Group::getName).toList();
		detail(in, "Rank", g.getRank());
		detail(in, "OP", g.isOp() ? "yes" : "no");
		detail(in, "Default group", g.equals(gh.getDefault()) ? "yes" : "no");
		detail(in, "Inherits from", ancestors.isEmpty() ? "-" : String.join(" > ", ancestors));
		detail(in, "Looks like", (g.getShownPrefix() == null ? "" : g.getShownPrefix()) + ChatColor.WHITE + "Player"
				+ (g.getShownSuffix() == null ? "" : g.getShownSuffix()));
		detail(in, "Players", ph.getPlayers(g).size());
		detail(in, "Permissions", g.getPermissions().isEmpty() ? "-" : String.join(", ", g.getPermissions()));
		detail(in, "Negated", g.getNegatedPermissions().isEmpty() ? "-" : String.join(", ", g.getNegatedPermissions()));
	}

	private void setRank(Input in) throws CommandFailedException {
		check(gh.setRank(in.get(group), in.get(Arguments.NUMBER)));
		CMD.success(in.sender(), "Set the rank of the group %s to %s!", in.get(group).getName(), in.get(Arguments.NUMBER));
	}

	private void setOp(Input in) throws CommandFailedException {
		boolean op = in.get(Arguments.BOOLEAN);
		check(gh.setOp(in.get(group), op));
		CMD.success(in.sender(), op ? "The group %s was opped!" : "The group %s was deopped!", in.get(group).getName());
	}
}
