package de.manator.mypermissions.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;
import de.manator.mypermissions.groups.Group;

/**
 * Clicks through the in-game menu of /group config
 */
class ConfigMenuTest extends PluginTest {

	private PlayerMock steve;
	private Group admin;

	@BeforeEach
	void openMenu() {
		steve = server.addPlayer("Steve");
		steve.setOp(true);
		plugin.getPlayerHandler().setManualOp("Steve", true);
		console("group create Admin");
		admin = plugin.getGroupHandler().getGroup("Admin");
		steve.performCommand("group config Admin");
		settle();
	}

	/** Clicks the item with the given name in the open menu */
	private void click(String name) {
		Inventory menu = steve.getOpenInventory().getTopInventory();
		for (int slot = 0; slot < menu.getSize(); slot++) {
			ItemStack item = menu.getItem(slot);
			if (item != null && item.getItemMeta() != null && name.equals(item.getItemMeta().getDisplayName())) {
				assertTrue(steve.simulateInventoryClick(slot).isCancelled(), "items must stay in the menu");
				settle();
				return;
			}
		}
		throw new AssertionError("The menu has no item " + name);
	}

	@Test
	void togglesOp() {
		click("Toggle OP");
		assertTrue(admin.isOp());

		click("Toggle OP");
		assertFalse(admin.isOp());
	}

	@Test
	void setsTheRank() {
		click("Set Rank");
		click("7");

		assertEquals(7, admin.getRank());
	}

	@Test
	void addsAndRemovesPlayers() {
		click("Add Player");
		click("Steve");
		assertTrue(plugin.getPlayerHandler().isInGroup("Steve", admin));

		steve.performCommand("group config Admin");
		click("Remove Player");
		click("Steve");
		assertFalse(plugin.getPlayerHandler().isInGroup("Steve", admin));
	}

	@Test
	void addsAndRemovesPermissions() {
		click("Add Permission");
		click("mypermissions.admin");
		assertTrue(plugin.getGroupHandler().getPermissions(admin).contains("mypermissions.admin"));

		steve.performCommand("group config Admin");
		click("Remove Permission");
		click("mypermissions.admin");
		assertFalse(plugin.getGroupHandler().getPermissions(admin).contains("mypermissions.admin"));
	}
}
