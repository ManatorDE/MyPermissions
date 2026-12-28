package de.manator.mypermissions.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import de.manator.mypermissions.PluginTest;

class CheckAndMigrateTest extends PluginTest {

	private PlayerMock steve;

	/** Steve is an admin with a permission that the group Player forbids. Player was added last. */
	private void createConflict() {
		steve = server.addPlayer("Steve");
		console("group create Admin");
		console("group setrank Admin 10");
		console("group add Admin a.b");
		console("group create Player");
		console("group negate Player a.b");
		console("group addplayer Steve Admin");
		console("group addplayer Steve Player");
	}

	/** Runs /mp migrate, which answers after it looked at all players in the background */
	private String migrate(String arguments) {
		StringBuilder text = new StringBuilder(answer("mp migrate" + arguments));
		long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!text.toString().matches("(?s).*(Nothing to do|Nothing was changed yet|The migration is finished).*")) {
			assertTrue(System.nanoTime() < timeout, text.toString());
			server.getScheduler().performOneTick();
			for (String line = server.getConsoleSender().nextMessage(); line != null; line = server.getConsoleSender().nextMessage()) {
				text.append(line.replaceAll("\u00a7.", "")).append('\n');
			}
		}
		settle();
		return text.toString();
	}

	@Test
	void newServersUseTheRank() {
		createConflict();

		assertTrue(steve.hasPermission("a.b"));
		assertTrue(migrate("").contains("Nothing to do"));
	}

	@Test
	void updatedServersKeepTheOldRuleUntilTheyAreMigrated() throws IOException {
		restartWithConfig("Prefix-Space: false\n"); // The file of an older version
		createConflict();
		assertFalse(steve.hasPermission("a.b"));

		String preview = migrate("");
		assertTrue(preview.contains("permissions of 1 players"), preview);
		assertTrue(preview.contains("- Steve: gets a.b"), preview);
		assertTrue(preview.contains("Nothing was changed yet"), preview);
		assertFalse(steve.hasPermission("a.b"));

		assertTrue(migrate(" confirm").contains("The migration is finished"));
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(migrate("").contains("Nothing to do"));
	}

	@Test
	void migratingBindsOfflinePlayers() throws IOException {
		restartWithConfig("UUID-Check: false\n");
		server.addPlayer("Steve").disconnect();
		restartWithConfig("UUID-Check: true\nRank-Decides: true\n");
		assertEquals(Set.of("Steve"), plugin.getPlayerHandler().getUnboundPlayers());

		assertTrue(migrate("").contains("1 players can be bound"));
		assertEquals(Set.of("Steve"), plugin.getPlayerHandler().getUnboundPlayers());

		migrate(" confirm");
		assertEquals(Set.of(), plugin.getPlayerHandler().getUnboundPlayers());
	}

	@Test
	void migrateExplainsItsArguments() {
		assertTrue(answer("mp migrate now").contains("Usage: /mp migrate [confirm|database|files]"));
	}

	@Test
	void checkShowsWhoDecides() {
		createConflict();

		assertEquals("""
				Steve has the permission a.b.
				- The group Admin (rank 10) has a.b (decides)
				- The group Player (rank 0) has negated a.b (overruled)
				""", answer("mp check Steve a.b"));

		console("permissions negate Steve a.b");
		String answer = answer("mp check steve A.B");
		assertTrue(answer.startsWith("Steve doesn't have the permission A.B.\n- The player has negated a.b (decides)"), answer);
	}

	@Test
	void checkKnowsPermissionsThatContainOthers() {
		createConflict();
		Permission shop = new Permission("shop.*", PermissionDefault.FALSE);
		shop.getChildren().put("shop.buy", true);
		server.getPluginManager().addPermission(shop);
		console("group add Admin shop.*");
		console("group add Admin unknown.*");

		assertTrue(answer("mp check Steve shop.buy").contains("- The group Admin (rank 10) has shop.*, which contains it (decides)"));
		assertTrue(answer("mp check Steve unknown.x").contains("the plugin that uses this permission has to support the *"));
	}

	@Test
	void checkExplainsOpAndOfflinePlayers() {
		createConflict();
		steve.setOp(true);
		plugin.getPlayerHandler().setManualOp("Steve", true);
		assertTrue(answer("mp check Steve x.y").contains("The player has OP."));

		steve.disconnect();

		assertTrue(answer("mp check Steve x.y").contains("Nothing is set about x.y for Steve."));
		assertTrue(answer("mp check Steve a.b").contains("Steve has the permission a.b."));
	}

	@Test
	void groupsInheritFromEachOther() {
		createConflict();
		console("group add Player inherited.x");
		console("group removeplayer Steve Player");
		assertFalse(steve.hasPermission("inherited.x"));

		assertTrue(answer("group setparent Admin Player").contains("The group Admin inherits from Player now!"));

		assertTrue(steve.hasPermission("inherited.x"));
		assertTrue(steve.hasPermission("a.b"));
		assertTrue(answer("mp check Steve inherited.x").contains("- The group Player (inherited by Admin, rank 10) has inherited.x (decides)"));
		assertTrue(answer("group info Admin").contains("- Inherits from: Player"));
		assertTrue(answer("group setparent Player Admin").contains("Admin already inherits from Player"));
		assertTrue(answer("group setparent Admin Admin").contains("A group can't inherit from itself!"));

		console("group removeparent Admin");
		assertFalse(steve.hasPermission("inherited.x"));
		assertTrue(answer("group removeparent Admin").contains("doesn't inherit from another group"));
	}

	@Test
	void deletingAParentTellsWhichGroupsAreAffected() {
		createConflict();
		console("group setparent Admin Player");

		assertTrue(answer("group delete Player").contains("These groups no longer inherit from it: Admin"));
	}
}
