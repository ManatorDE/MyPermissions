package de.manator.mypermissions.config;

import java.util.List;
import java.util.Locale;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.ItemStack;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.commands.BukkitSource;
import de.manator.mypermissions.commands.CMD;
import de.manator.mypermissions.groups.Group;
import net.md_5.bungee.api.ChatColor;

/**
 * A menu with a list of entries on several pages, a filter and a search
 * @author ManatorDE
 */
public abstract class ListMenu extends ConfigMenu {

	private static final int PAGE_SIZE = 45;
	private static final int BACK = 45;
	private static final int PREVIOUS = 48;
	private static final int PAGE = 49;
	private static final int NEXT = 50;
	private static final int FILTER = 52;
	private static final int SEARCH = 53;

	/**
	 * The name of the entries, for example "players"
	 */
	private final String entryName;

	/**
	 * The names of the filters. The first one shows everything.
	 */
	private final List<String> filters;

	/**
	 * The entries on all pages. They only change with the filter or search, so that no entry moves
	 * under the cursor after a click.
	 */
	private List<String> entries = List.of();

	private int filter;
	private String search = "";
	private int page;

	/**
	 * The constructor of ListMenu
	 * @param main A reference to the Main object of MyPermissions
	 * @param group The group to be configured
	 * @param section The name of the menu
	 * @param filters The names of the filters. The first one has to show everything.
	 */
	protected ListMenu(Main main, Group group, String section, List<String> filters) {
		super(main, group, 54, section);
		this.entryName = section.toLowerCase(Locale.ROOT);
		this.filters = filters;
	}

	/**
	 * Reads the current values of the group. Gets called before the other methods.
	 */
	protected abstract void load();

	/**
	 * Gets all entries in the order in which they are shown
	 * @return The entries
	 */
	protected abstract List<String> getEntries();

	/**
	 * Checks if a filter shows an entry
	 * @param entry The entry
	 * @param filter The index of the filter, at least 1
	 * @return True if the entry is shown
	 */
	protected abstract boolean matches(String entry, int filter);

	/**
	 * Creates the item of an entry
	 * @param entry The entry
	 * @return The item
	 */
	protected abstract ItemStack icon(String entry);

	/**
	 * Changes an entry after a click
	 * @param entry The entry
	 * @param click The type of the click
	 */
	protected abstract void change(String entry, ClickType click);

	/**
	 * Searches the entries for the current filter and search and shows the first page
	 */
	protected void updateEntries() {
		load();
		String text = search.toLowerCase(Locale.ROOT);
		entries = getEntries().stream()
				.filter(entry -> filter == 0 || matches(entry, filter))
				.filter(entry -> entry.toLowerCase(Locale.ROOT).contains(text))
				.toList();
		page = 0;
		render();
	}

	@Override
	public void render() {
		load();
		for (int i = 0; i < PAGE_SIZE; i++) {
			int index = page * PAGE_SIZE + i;
			inv.setItem(i, index < entries.size() ? icon(entries.get(index)) : null);
		}
		if (entries.isEmpty()) {
			inv.setItem(22, item(Material.STRUCTURE_VOID, ChatColor.RED + "Nothing found",
					ChatColor.GRAY + "No " + entryName + " match the filter and search."));
		}

		fill(PAGE_SIZE, inv.getSize());
		inv.setItem(BACK, item(Material.OAK_DOOR, ChatColor.AQUA + "Back"));
		if (page > 0) {
			inv.setItem(PREVIOUS, item(Material.ARROW, ChatColor.AQUA + "Previous page"));
		}
		inv.setItem(PAGE, item(Material.PAPER, ChatColor.AQUA + "Page " + (page + 1) + " of " + (lastPage() + 1),
				value("Shown " + entryName, entries.size())));
		if (page < lastPage()) {
			inv.setItem(NEXT, item(Material.ARROW, ChatColor.AQUA + "Next page"));
		}

		String[] options = new String[filters.size() + 2];
		for (int i = 0; i < filters.size(); i++) {
			options[i] = (i == filter ? ChatColor.GREEN + "\u25b6 " : ChatColor.DARK_GRAY + "  ") + filters.get(i);
		}
		options[filters.size()] = "";
		options[filters.size() + 1] = hint("Click", "switch");
		inv.setItem(FILTER, item(Material.HOPPER, ChatColor.AQUA + "Filter", options));

		if (search.isEmpty()) {
			inv.setItem(SEARCH, item(Material.COMPASS, ChatColor.AQUA + "Search", hint("Left click", "search")));
		} else {
			inv.setItem(SEARCH, item(Material.COMPASS, ChatColor.AQUA + "Search", true,
					List.of(value("Current", search), "", hint("Left click", "search"), hint("Right click", "show everything"))));
		}
	}

	@Override
	public void clicked(Player p, int slot, ClickType click) {
		if (slot < PAGE_SIZE) {
			int index = page * PAGE_SIZE + slot;
			if (index < entries.size()) {
				load();
				change(entries.get(index), click);
				changed();
			}
			return;
		}
		switch (slot) {
			case BACK -> new GroupConfig(main, getGroup()).open(p);
			case PREVIOUS -> {
				if (page > 0) {
					page--;
					render();
				}
			}
			case NEXT -> {
				if (page < lastPage()) {
					page++;
					render();
				}
			}
			case FILTER -> {
				filter = (filter + 1) % filters.size();
				updateEntries();
			}
			case SEARCH -> {
				if (click.isRightClick()) {
					search = "";
					updateEntries();
				} else {
					CMD.sendMessage(new BukkitSource(p), ChatColor.GREEN + "Type a part of the name into the chat to search the " + entryName + ".");
					main.getConfigs().askForText(p, this, input -> {
						search = input.trim();
						updateEntries();
					});
				}
			}
			default -> {
				// The other slots have no function
			}
		}
	}

	private int lastPage() {
		return Math.max(0, (entries.size() - 1) / PAGE_SIZE);
	}
}
