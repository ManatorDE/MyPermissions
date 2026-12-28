package de.manator.mypermissions.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
		return PlayerData.EMPTY.withPermissions(granted).withNegatedPermissions(negated);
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
}
