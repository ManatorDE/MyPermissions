package de.manator.mypermissions.config;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.commands.Arguments;
import de.manator.mypermissions.commands.BukkitSource;
import de.manator.mypermissions.commands.CMD;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import net.md_5.bungee.api.ChatColor;

/**
 * The start page of /group config. It shows all settings of a group and changes the simple ones.
 * @author ManatorDE
 */
public class GroupConfig extends ConfigMenu {

	private static final int INFO = 4;
	private static final int PREFIX = 11;
	private static final int RANK = 13;
	private static final int SUFFIX = 15;
	private static final int PLAYERS = 28;
	private static final int PERMISSIONS = 30;
	private static final int OP = 32;
	private static final int DEFAULT = 34;
	private static final int PARENT = 40;
	private static final int CLOSE = 49;

	/**
	 * The constructor of GroupConfig
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 */
	public GroupConfig(Main main, Group group) {
		super(main, group, 54, "Settings");
		render();
	}

	@Override
	public void render() {
		Group g = getGroup();
		if (g == null) {
			return;
		}
		GroupHandler gh = main.getGroupHandler();
		boolean isDefault = g.equals(gh.getDefault());
		int players = main.getPlayerHandler().getPlayers(g).size();
		int granted = gh.getPermissions(g).size();
		int negated = gh.getNegatedPermissions(g).size();

		fill(0, inv.getSize());
		inv.setItem(INFO, item(Material.BOOK, ChatColor.AQUA + g.getName(),
				ChatColor.GRAY + "Players of this group look like this:",
				text(g.getShownPrefix()) + ChatColor.WHITE + "Player" + text(g.getShownSuffix()),
				"",
				value("Rank", g.getRank()),
				value("Players", players),
				value("Granted permissions", granted),
				value("Negated permissions", negated)));

		inv.setItem(PREFIX, textItem(Material.NAME_TAG, "Prefix", g.getPrefix()));
		inv.setItem(SUFFIX, textItem(Material.OAK_SIGN, "Suffix", g.getSuffix()));
		inv.setItem(RANK, item(Material.EXPERIENCE_BOTTLE, ChatColor.AQUA + "Rank",
				value("Current", g.getRank()),
				"",
				ChatColor.GRAY + "If a player has several groups, the",
				ChatColor.GRAY + "highest rank sets the prefix and suffix.",
				"",
				hint("Left click", "increase"),
				hint("Right click", "decrease"),
				hint("Hold shift", "change it by 10")));

		inv.setItem(OP, item(g.isOp() ? Material.LIME_DYE : Material.GRAY_DYE, ChatColor.AQUA + "Operator", g.isOp(),
				List.of(state(g.isOp()),
						"",
						ChatColor.GRAY + "All players of this group get OP.",
						"",
						hint("Click", g.isOp() ? "turn off" : "turn on"))));
		inv.setItem(DEFAULT, item(isDefault ? Material.LIME_DYE : Material.GRAY_DYE, ChatColor.AQUA + "Default group", isDefault,
				List.of(state(isDefault),
						"",
						ChatColor.GRAY + "Players get the default group when they join.",
						ChatColor.GRAY + "Only one group can be the default group.",
						"",
						hint("Click", isDefault ? "turn off" : "turn on"))));

		inv.setItem(PLAYERS, item(Material.PLAYER_HEAD, ChatColor.AQUA + "Players",
				value("In this group", players),
				"",
				hint("Click", "add or remove players")));
		inv.setItem(PERMISSIONS, item(Material.WRITABLE_BOOK, ChatColor.AQUA + "Permissions",
				value("Granted", granted),
				value("Negated", negated),
				"",
				hint("Click", "change permissions")));
		inv.setItem(PARENT, item(Material.BOOKSHELF, ChatColor.AQUA + "Inheritance",
				value("Inherits from", g.getParent() == null ? "nobody" : g.getParent().getName()),
				"",
				ChatColor.GRAY + "The group gets all permissions of the other one",
				ChatColor.GRAY + "and its prefix and suffix, if it has none itself.",
				ChatColor.GRAY + "Rank and OP are not inherited.",
				"",
				hint("Click", "choose a group")));
		inv.setItem(CLOSE, item(Material.BARRIER, ChatColor.RED + "Close"));
	}

	@Override
	public void clicked(Player p, int slot, ClickType click) {
		Group g = getGroup();
		GroupHandler gh = main.getGroupHandler();
		switch (slot) {
			case PREFIX -> {
				if (!click.isRightClick()) {
					askFor(p, "prefix", g.getPrefix());
				} else if (g.getPrefix() != null) {
					gh.deletePrefix(g);
					changed();
				}
			}
			case SUFFIX -> {
				if (!click.isRightClick()) {
					askFor(p, "suffix", g.getSuffix());
				} else if (g.getSuffix() != null) {
					gh.deleteSuffix(g);
					changed();
				}
			}
			case RANK -> {
				int step = click.isShiftClick() ? 10 : 1;
				// The command allows negative ranks. They are kept, but the menu stops at 0
				int rank = click.isRightClick() ? Math.max(Math.min(g.getRank(), 0), g.getRank() - step) : g.getRank() + step;
				if (rank != g.getRank()) {
					gh.setRank(g, rank);
					changed();
				}
			}
			case OP -> {
				gh.setOp(g, !g.isOp());
				changed();
			}
			case DEFAULT -> {
				if (g.equals(gh.getDefault())) {
					gh.removeDefault();
				} else {
					main.setDefaultGroup(g);
				}
				changed();
			}
			case PLAYERS -> new PlayerMenu(main, g).open(p);
			case PERMISSIONS -> new PermissionMenu(main, g).open(p);
			case PARENT -> new ParentMenu(main, g).open(p);
			case CLOSE -> main.getConfigs().close(p);
			default -> {
				// The other slots have no function
			}
		}
	}

	/**
	 * Lets a player type a new prefix or suffix
	 * @param p The player
	 * @param setting prefix or suffix
	 * @param current The current value
	 */
	private void askFor(Player p, String setting, String current) {
		CMD.sendMessage(new BukkitSource(p), ChatColor.GREEN + "Type the new " + setting + " of the group " + ChatColor.GOLD + groupName
				+ ChatColor.GREEN + " into the chat. Colors work with " + ChatColor.GOLD + "&" + ChatColor.GREEN
				+ ". To keep spaces at the start or end, put it in quotes: " + ChatColor.GOLD + "\"&c[Admin] \"");
		if (current != null) {
			CMD.sendMessage(new BukkitSource(p), ChatColor.GREEN + "Current " + setting + ": " + ChatColor.GOLD + "\""
					+ current.replace(ChatColor.COLOR_CHAR, '&') + "\"");
		}
		main.getConfigs().askForText(p, this, input -> {
			Group g = getGroup();
			String text = ChatColor.translateAlternateColorCodes('&', Arguments.unquote(input));
			if (text.isBlank()) {
				CMD.sendMessage(new BukkitSource(p), ChatColor.RED + "The " + setting + " can't be empty!");
				return;
			}
			if (setting.equals("prefix")) {
				main.getGroupHandler().setPrefix(g, text);
			} else {
				main.getGroupHandler().setSuffix(g, text);
			}
			CMD.sendMessage(new BukkitSource(p), ChatColor.GREEN + "The " + setting + " of the group " + ChatColor.GOLD + groupName
					+ ChatColor.GREEN + " was set to " + ChatColor.RESET + text);
			main.reloadPlayers();
		});
	}

	private static ItemStack textItem(Material material, String name, String current) {
		List<String> lore = new ArrayList<>();
		lore.add(ChatColor.GRAY + "Current: " + (current == null ? ChatColor.DARK_GRAY + "none" : ChatColor.WHITE + current));
		lore.add("");
		lore.add(hint("Left click", "change"));
		if (current != null) {
			lore.add(hint("Right click", "remove"));
		}
		return item(material, ChatColor.AQUA + name, false, lore);
	}

	private static String state(boolean on) {
		return on ? ChatColor.GREEN + "On" : ChatColor.RED + "Off";
	}

	private static String text(String value) {
		return value == null ? "" : value;
	}
}
