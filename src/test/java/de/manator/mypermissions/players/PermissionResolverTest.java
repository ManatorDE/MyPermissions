package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PermissionResolver.Setting;
import de.manator.mypermissions.players.PlayerData.Kind;

class PermissionResolverTest {

	@TempDir
	Path folder;

	private GroupHandler groups;

	@BeforeEach
	void setUp() {
		groups = new GroupHandler(folder.toFile());
	}

	private Group group(String name, List<String> granted, List<String> negated) {
		groups.addGroup(name);
		Group g = groups.getGroup(name);
		groups.setPermissions(granted, g);
		groups.setNegatedPermissions(negated, g);
		return g;
	}

	private static PlayerData player(List<String> granted, List<String> negated) {
		return PlayerData.EMPTY.with(Kind.PERMISSION, granted).with(Kind.NEGATION, negated);
	}

	@Test
	void withoutAnythingThereAreNoPermissions() {
		assertTrue(PermissionResolver.resolve(List.of(), PlayerData.EMPTY).isEmpty());
	}

	@Test
	void negationWinsInsideOfAGroup() {
		Group admin = group("Admin", List.of("a", "b"), List.of("a"));

		assertEquals(Map.of("a", false, "b", true), PermissionResolver.resolve(List.of(admin), PlayerData.EMPTY));
	}

	@Test
	void thePlayerBeatsTheGroups() {
		Group admin = group("Admin", List.of("a"), List.of("b"));

		assertEquals(Map.of("a", false, "b", true),
				PermissionResolver.resolve(List.of(admin), player(List.of("b"), List.of("a"))));
	}

	@Test
	void upperAndLowerCaseAreTheSamePermission() {
		Group admin = group("Admin", List.of("My.Permission"), List.of());

		assertEquals(Map.of("my.permission", false),
				PermissionResolver.resolve(List.of(admin), player(List.of(), List.of("my.PERMISSION"))));
	}

	@Test
	void whatIsAppliedLastStandsAtTheEnd() {
		Group first = group("First", List.of("a.*", "b"), List.of());
		Group second = group("Second", List.of("a.*"), List.of());

		assertEquals(List.of("b", "a.*"),
				new ArrayList<>(PermissionResolver.resolve(List.of(first, second), PlayerData.EMPTY).keySet()));
	}

	@Test
	void theInternalPermissionOfAPlayerCanNotBeGranted() {
		assertTrue(PermissionResolver.resolve(List.of(), player(List.of("MyPermissions.player.x"), List.of())).isEmpty());
	}

	@Test
	void theHigherRankDecides() {
		Group admin = group("Admin", List.of("a"), List.of());
		Group player = group("Player", List.of(), List.of("a"));
		groups.setRank(admin, 10);

		List<Group> saved = List.of(admin, player);

		assertEquals(Map.of("a", true), PermissionResolver.resolve(PermissionResolver.sort(saved, true), PlayerData.EMPTY));
		assertEquals(Map.of("a", false), PermissionResolver.resolve(PermissionResolver.sort(saved, false), PlayerData.EMPTY));
	}

	@Test
	void betweenEqualRanksTheLastGroupDecides() {
		Group first = group("First", List.of("a"), List.of());
		Group second = group("Second", List.of(), List.of("a"));

		assertEquals(Map.of("a", false),
				PermissionResolver.resolve(PermissionResolver.sort(List.of(first, second), true), PlayerData.EMPTY));
	}

	@Test
	void findsPermissionsInsideOfOthers() {
		Map<String, Map<String, Boolean>> registered = Map.of(
				"shop.*", Map.of("shop.user", true, "shop.closed", false),
				"shop.user", Map.of("shop.buy", true, "shop.*", true)); // The loop must not hang

		Setting granted = new Setting(null, null, "Shop.*", true);
		Setting negated = new Setting(null, null, "shop.*", false);

		assertEquals(true, effect(granted, "shop.buy", registered));
		assertEquals(false, effect(granted, "shop.closed", registered));
		assertEquals(false, effect(negated, "shop.buy", registered));
		assertEquals(true, effect(negated, "shop.closed", registered));
		assertNull(effect(granted, "other", registered));
	}

	private static Boolean effect(Setting setting, String permission, Map<String, Map<String, Boolean>> registered) {
		return PermissionResolver.effect(setting, permission, node -> registered.getOrDefault(node, Map.of()));
	}

	@Test
	void ownSettingsBeatInheritedOnes() {
		Group player = group("Player", List.of("a", "b"), List.of("c"));
		Group admin = group("Admin", List.of("c"), List.of("a"));
		groups.setParent(admin, player);

		assertEquals(Map.of("a", false, "b", true, "c", true), PermissionResolver.resolve(List.of(admin), PlayerData.EMPTY));
	}
}
