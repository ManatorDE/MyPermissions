package de.manator.mypermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/**
 * Builds random groups that contradict each other and compares what the player can do with the rules in the README,
 * written down a second time in the simplest way
 */
class RandomPermissionsTest extends PluginTest {

	private static final List<String> GROUPS = List.of("A", "B", "C", "D");
	private static final List<String> NODES = List.of("n.one", "n.two", "n.three", "n.all");

	/** The settings of a group or player: true is granted, false is negated */
	private final Map<String, Map<String, Boolean>> settings = new HashMap<>();
	private final Map<String, String> parents = new HashMap<>();

	private void apply(String holder, Map<String, Boolean> result) {
		if (parents.containsKey(holder)) {
			apply(parents.get(holder), result);
		}
		// Inside of a group, a negation is stronger. n.all contains the first two.
		for (boolean value : new boolean[] { true, false }) {
			settings.get(holder).forEach((node, set) -> {
				if (set == value) {
					result.put(node, value);
					if (node.equals("n.all")) {
						result.put("n.one", value);
						result.put("n.two", value);
					}
				}
			});
		}
	}

	@ParameterizedTest
	@ValueSource(longs = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20 })
	void playersCanDoWhatTheRulesSay(long seed) {
		Random random = new Random(seed);
		server.getPluginManager().addPermission(
				new Permission("n.all", PermissionDefault.FALSE, Map.of("n.one", true, "n.two", true)));
		PlayerMock steve = server.addPlayer("Steve");
		for (int i = 0; i < GROUPS.size(); i++) {
			String group = GROUPS.get(i);
			console("group create " + group);
			console("group setrank " + group + " " + i);
			if (i > 0 && random.nextBoolean()) {
				parents.put(group, GROUPS.get(random.nextInt(i)));
				console("group setparent " + group + " " + parents.get(group));
			}
			set(random, group, "group add " + group, "group negate " + group);
		}
		set(random, "Steve", "permissions add Steve", "permissions negate Steve");
		List<String> memberOf = GROUPS.stream().filter(group -> random.nextBoolean()).toList();
		memberOf.reversed().forEach(group -> console("group addplayer Steve " + group)); // The order must not matter

		Map<String, Boolean> expected = new HashMap<>();
		memberOf.forEach(group -> apply(group, expected)); // The highest rank comes last
		apply("Steve", expected);

		for (String node : NODES) {
			boolean allowed = expected.getOrDefault(node, false);
			String setup = node + " with " + settings + ", parents " + parents + ", in " + memberOf;
			assertEquals(allowed, steve.hasPermission(node), setup);
			String check = answer("mp check Steve " + node);
			assertEquals(allowed, check.contains("Steve has the permission"), setup + ": " + check);
			// The explanation has to name the setting that decides, not another plugin
			assertEquals(expected.containsKey(node), !check.contains("another plugin"), setup + ": " + check);
		}
	}

	private void set(Random random, String holder, String grant, String negate) {
		Map<String, Boolean> chosen = new HashMap<>();
		for (String node : NODES) {
			if (random.nextInt(3) == 0) {
				boolean value = random.nextBoolean();
				chosen.put(node, value);
				console((value ? grant : negate) + " " + node);
			}
		}
		settings.put(holder, chosen);
	}
}
