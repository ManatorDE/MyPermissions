package de.manator.mypermissions.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.config.ConfigMenu;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;

/**
 * Clicks through the in-game menu of /group config
 */
class ConfigMenuTest extends PluginTest {

	private static final String PERMISSION = "mypermissions.admin";

	private PlayerMock steve;
	private Group admin;
	private GroupHandler groups;

	@BeforeEach
	void openMenu() {
		steve = server.addPlayer("Steve");
		steve.setOp(true);
		plugin.getPlayerHandler().setManualOp("Steve", true);
		console("group create Admin");
		groups = plugin.getGroupHandler();
		admin = groups.getGroup("Admin");
		steve.performCommand("group config Admin");
		settle();
	}

	private static Inventory menu(PlayerMock player) {
		return player.getOpenInventory().getTopInventory();
	}

	private static boolean hasMenu(PlayerMock player) {
		return menu(player) != null && menu(player).getHolder() instanceof ConfigMenu;
	}

	/** Finds the slot of an item by its name without colors, or -1 */
	private static int find(PlayerMock player, String name) {
		Inventory menu = menu(player);
		for (int slot = 0; slot < menu.getSize(); slot++) {
			ItemStack item = menu.getItem(slot);
			if (item != null && item.getItemMeta() != null && name.equals(plain(item.getItemMeta().getDisplayName()))) {
				return slot;
			}
		}
		return -1;
	}

	private static String plain(String text) {
		return text.replaceAll("\u00a7.", "");
	}

	private static String lore(PlayerMock player, String name) {
		List<String> lore = menu(player).getItem(find(player, name)).getItemMeta().getLore();
		return plain(String.join("\n", lore));
	}

	private static void click(PlayerMock player, String name, ClickType type) {
		int slot = find(player, name);
		assertTrue(slot >= 0, "The menu has no item " + name);
		assertTrue(player.simulateInventoryClick(player.getOpenInventory(), type, slot).isCancelled(), "items must stay in the menu");
	}

	/** Clicks an item that changes the group or opens another menu */
	private void click(String name, ClickType type) {
		click(steve, name, type);
		settle();
	}

	private void click(String name) {
		click(name, ClickType.LEFT);
	}

	/** Types a text into the chat and waits until the menu is open again */
	private void type(String text) {
		assertFalse(hasMenu(steve), "the menu has to close, otherwise nobody can type");
		steve.chat(text);
		server.getScheduler().waitAsyncEventsFinished();
		server.getScheduler().performTicks(3);
		assertTrue(hasMenu(steve), "the menu has to open again");
	}

	@Test
	void togglesOp() {
		click("Operator");
		assertTrue(admin.isOp());
		assertTrue(lore(steve, "Operator").startsWith("On"));

		click("Operator");
		assertFalse(admin.isOp());
		assertTrue(lore(steve, "Operator").startsWith("Off"));
	}

	@Test
	void togglesTheDefaultGroup() {
		click("Default group");
		assertEquals(admin, groups.getDefault());

		click("Default group");
		assertNull(groups.getDefault());
	}

	@Test
	void changesTheRank() {
		click("Rank");
		click("Rank", ClickType.SHIFT_LEFT);
		assertEquals(11, admin.getRank());

		click("Rank", ClickType.RIGHT);
		assertEquals(10, admin.getRank());

		click("Rank", ClickType.SHIFT_RIGHT);
		click(steve, "Rank", ClickType.RIGHT);
		assertEquals(0, admin.getRank(), "the menu stops at 0");
	}

	@Test
	void keepsNegativeRanks() {
		groups.setRank(admin, -5);

		click(steve, "Rank", ClickType.RIGHT);
		assertEquals(-5, admin.getRank());

		click("Rank");
		assertEquals(-4, admin.getRank());
	}

	@Test
	void setsAndRemovesThePrefix() {
		click("Prefix");
		type("\"&c[The Admin] \"");
		assertEquals("\u00a7c[The Admin] ", admin.getPrefix());
		assertTrue(lore(steve, "Admin").contains("[The Admin] Player"));

		click("Prefix", ClickType.RIGHT);
		assertNull(admin.getPrefix());
	}

	@Test
	void setsAndRemovesTheSuffix() {
		click("Suffix");
		type("&7*");
		assertEquals("\u00a77*", admin.getSuffix());

		click("Suffix", ClickType.RIGHT);
		assertNull(admin.getSuffix());
	}

	@Test
	void typingCanBeCancelled() {
		click("Prefix");
		type("cancel");

		assertNull(admin.getPrefix());
	}

	@Test
	void onlyTheNextMessageIsTheText() {
		PlayerMock alex = server.addPlayer("Alex");
		click("Prefix");
		alex.chat("Hello");
		type("[A]");
		steve.chat("Hi");
		server.getScheduler().waitAsyncEventsFinished();
		server.getScheduler().performTicks(3);

		assertEquals("[A]", admin.getPrefix());
	}

	@Test
	void stopsWaitingForATextAfterAMinute() {
		click("Prefix");
		server.getScheduler().performTicks(61 * 20L);
		steve.chat("Hello");
		server.getScheduler().waitAsyncEventsFinished();
		server.getScheduler().performTicks(3);

		assertNull(admin.getPrefix());
		assertFalse(hasMenu(steve));
	}

	@Test
	void stopsWaitingForATextWhenAMenuOpens() {
		click("Prefix");
		steve.performCommand("group config Admin");
		steve.chat("Hello");
		server.getScheduler().waitAsyncEventsFinished();
		server.getScheduler().performTicks(3);

		assertNull(admin.getPrefix());
	}

	@Test
	void addsAndRemovesPlayers() {
		click("Players");
		click("Steve");
		assertTrue(plugin.getPlayerHandler().isInGroup("Steve", admin));
		assertTrue(lore(steve, "Steve").startsWith("In this group"));

		click("Steve");
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", admin));

		click("Back");
		assertTrue(find(steve, "Operator") >= 0);
	}

	@Test
	void showsPlayersWithLongNames() {
		plugin.getPlayerHandler().addPlayer("ANameThatIsTooLongForAHead");

		click("Players");

		assertTrue(find(steve, "ANameThatIsTooLongForAHead") >= 0);
	}

	@Test
	void grantsAndNegatesPermissions() {
		click("Permissions");
		click(steve, "Search", ClickType.LEFT);
		server.getScheduler().performTicks(2);
		type("MyPermissions.");

		click(PERMISSION);
		assertEquals(List.of(PERMISSION), groups.getPermissions(admin));
		assertTrue(lore(steve, PERMISSION).startsWith("Granted"));

		click(PERMISSION, ClickType.RIGHT);
		assertEquals(List.of(), groups.getPermissions(admin));
		assertEquals(List.of(PERMISSION), groups.getNegatedPermissions(admin));
		assertTrue(lore(steve, PERMISSION).startsWith("Negated"));

		click(PERMISSION, ClickType.RIGHT);
		assertEquals(List.of(), groups.getNegatedPermissions(admin));
		assertTrue(lore(steve, PERMISSION).startsWith("Not set"));
	}

	@Test
	void filtersPermissions() {
		groups.addPermission(admin, "custom.granted");
		groups.negatePermission(admin, "custom.negated");
		click("Permissions");

		click(steve, "Filter", ClickType.LEFT);
		assertTrue(find(steve, "custom.granted") >= 0);
		assertEquals(-1, find(steve, "custom.negated"));

		// The entry stays until the filter changes, so that a second click can't hit another one
		click("custom.granted");
		assertTrue(lore(steve, "custom.granted").startsWith("Not set"));

		click(steve, "Filter", ClickType.LEFT);
		assertTrue(find(steve, "custom.negated") >= 0);
		assertEquals(-1, find(steve, "custom.granted"));
	}

	@Test
	void showsLongListsOnSeveralPages() {
		for (int i = 100; i < 200; i++) {
			groups.addPermission(admin, "custom." + i);
		}
		click("Permissions");
		click(steve, "Filter", ClickType.LEFT);
		assertTrue(find(steve, "custom.144") >= 0);
		assertEquals(-1, find(steve, "custom.145"));
		assertEquals(-1, find(steve, "Previous page"));

		click(steve, "Next page", ClickType.LEFT);
		assertTrue(find(steve, "custom.145") >= 0);
		click(steve, "Next page", ClickType.LEFT);
		assertTrue(find(steve, "Page 3 of 3") >= 0);
		assertTrue(find(steve, "custom.199") >= 0);
		assertEquals(-1, find(steve, "Next page"));

		click(steve, "Previous page", ClickType.LEFT);
		assertTrue(find(steve, "Page 2 of 3") >= 0);
	}

	@Test
	void showsWhenNothingWasFound() {
		click("Permissions");
		click(steve, "Search", ClickType.LEFT);
		server.getScheduler().performTicks(2);
		type("doesnotexist");
		assertTrue(find(steve, "Nothing found") >= 0);

		click(steve, "Search", ClickType.RIGHT);
		assertEquals(-1, find(steve, "Nothing found"));
	}

	@Test
	void severalPlayersCanUseMenus() {
		console("group create Builder");
		PlayerMock alex = server.addPlayer("Alex");
		alex.setOp(true);
		plugin.getPlayerHandler().setManualOp("Alex", true);
		alex.performCommand("group config builder");
		assertNotSame(menu(steve), menu(alex));

		click(steve, "Prefix", ClickType.LEFT);
		click(alex, "Suffix", ClickType.LEFT);
		server.getScheduler().performTicks(2);
		alex.chat("[B]");
		type("[A]");

		assertEquals("[A]", admin.getPrefix());
		assertEquals("[B]", groups.getGroup("Builder").getSuffix());
	}

	@Test
	void ignoresDoubleClicks() {
		click(steve, "Operator", ClickType.DOUBLE_CLICK);

		assertFalse(admin.isOp());
	}

	@Test
	void needsThePermissionForEveryClick() {
		plugin.getPlayerHandler().setManualOp("Steve", false);
		steve.setOp(false);

		click(steve, "Operator", ClickType.LEFT);
		server.getScheduler().performTicks(2);

		assertFalse(admin.isOp());
		assertFalse(hasMenu(steve));
	}

	@Test
	void closesWhenTheGroupIsDeleted() {
		console("group delete Admin");
		server.getScheduler().performTicks(2);

		assertFalse(hasMenu(steve));
	}

	@Test
	void closesWithTheButtonAndThePlugin() {
		click("Close");
		assertFalse(hasMenu(steve));

		steve.performCommand("group config Admin");
		assertTrue(hasMenu(steve));
		server.getPluginManager().disablePlugin(plugin);
		assertFalse(hasMenu(steve));
	}

	@Test
	void doesNotTouchTheWorld() {
		Material before = steve.getLocation().getBlock().getType();
		click("Prefix");

		assertEquals(before, steve.getLocation().getBlock().getType());
	}

	@Test
	void ignoresOtherInventories() {
		Inventory chest = server.createInventory(null, 9);
		chest.setItem(0, new ItemStack(Material.DIRT));
		steve.openInventory(chest);

		assertFalse(steve.simulateInventoryClick(0).isCancelled());
	}

	@Test
	void setsAndRemovesTheParent() {
		console("group create Player");
		click("Inheritance");
		assertTrue(find(steve, "Admin") < 0, "a group can't inherit from itself");

		click("Player");
		assertEquals("Player", admin.getParent().getName());
		assertTrue(lore(steve, "Player").startsWith("Parent of this group"));

		click("Player");
		assertNull(admin.getParent());
	}
}
