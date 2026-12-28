package de.manator.mypermissions.commands;

import java.util.Collection;
import java.util.List;
import java.util.function.Function;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * The group command
 * @author ManatorDE
 */
public class GroupCMD extends SubCommands {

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

	private final Argument<Group> group;
	private final Argument<Group> source;
	private final Argument<Group> newGroupOfPlayer;
	private final Argument<Group> groupOfPlayer;
	private final Argument<String> player;
	private final Argument<String> granted;
	private final Argument<String> negated;

	/**
	 * The constructor of GroupCMD
	 * @param main A reference to the Main object of MyPermissions
	 */
	public GroupCMD(Main main) {
		super(main, "group");
		gh = main.getGroupHandler();
		ph = main.getPlayerHandler();
		group = arguments.group;
		player = arguments.player;
		source = arguments.group("group to copy", before -> arguments.groupNames());
		newGroupOfPlayer = arguments.group("group",
				before -> arguments.groupNames().stream().filter(name -> !groupsOf(before).contains(name)).toList());
		groupOfPlayer = arguments.group("group", this::groupsOf);
		granted = Arguments.permissionOf(ofGroup(Group::getPermissions));
		negated = Arguments.permissionOf(ofGroup(Group::getNegatedPermissions));

		add("create", "Creates a group, optionally with the permissions and rank of another one", 1, this::create, NEW_GROUP, source);
		add("delete", "Deletes a group", this::delete, group);
		add("config", "Opens the menu of a group", this::config, group);
		add("add", "Adds a permission", this::addPermission, group, Arguments.PERMISSION);
		add("remove", "Removes a permission", this::removePermission, group, granted);
		add("negate", "Forbids a permission", this::negate, group, Arguments.PERMISSION);
		add("removenegation", "Removes a negated permission", this::removeNegation, group, negated);
		add("addplayer", "Adds a player to a group", this::addPlayer, player, newGroupOfPlayer);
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
		main.getConfigs().updateGroups();
	}

	private void delete(Input in) throws CommandFailedException {
		Group g = in.get(group);
		check(gh.deleteGroup(g));
		main.groupDeleted(g);
		CMD.success(in.sender(), "The group %s was deleted!", g.getName());
	}

	private void config(Input in) throws CommandFailedException {
		if (!(in.sender() instanceof Player p)) {
			throw new CommandFailedException("Only players can open the menu!");
		}
		p.openInventory(main.getConfigs().getGroupConfig(in.get(group).getName()));
	}

	private void addPermission(Input in) throws CommandFailedException {
		Group g = in.get(group);
		String permission = in.get(Arguments.PERMISSION);
		if (g.getPermissions().contains(permission)) {
			throw new CommandFailedException("The group %s already has the permission %s!", g.getName(), permission);
		}
		check(gh.addPermission(g, permission));
		CMD.success(in.sender(), "The permission %s was added to the group %s!", permission, g.getName());
		if (g.getNegatedPermissions().contains(permission)) {
			CMD.error(in.sender(), "It has no effect yet, because it is also negated. Use %s to change that.",
					"/group removenegation " + g.getName() + " " + permission);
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
		String permission = in.get(Arguments.PERMISSION);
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
		if (ph.isInGroup(name, g)) {
			throw new CommandFailedException("%s is already in the group %s!", name, g.getName());
		}
		check(ph.addGroup(g, name));
		CMD.success(in.sender(), "Added %s to the group %s!", name, g.getName());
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
					"/excludefromdefault " + name + " true");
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
		groups.forEach(g -> CMD.sendMessage(in.sender(), "-" + g));
	}

	private void setDefault(Input in) throws CommandFailedException {
		Group g = in.get(group);
		check(main.setDefaultGroup(g));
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
