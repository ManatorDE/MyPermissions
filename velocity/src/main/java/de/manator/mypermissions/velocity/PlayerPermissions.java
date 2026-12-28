package de.manator.mypermissions.velocity;

import java.util.Locale;
import java.util.Map;

import com.velocitypowered.api.permission.PermissionFunction;
import com.velocitypowered.api.permission.Tristate;

/**
 * Answers the proxy and its plugins if a player has a permission
 * @author ManatorDE
 */
class PlayerPermissions implements PermissionFunction {

	/**
	 * Decides about everything that isn't set in MyPermissions
	 */
	private final PermissionFunction fallback;

	private volatile Map<String, Boolean> permissions = Map.of();

	PlayerPermissions(PermissionFunction fallback) {
		this.fallback = fallback;
	}

	/**
	 * Replaces all permissions
	 * @param permissions The permissions in lower case, false if they are negated
	 */
	void set(Map<String, Boolean> permissions) {
		this.permissions = permissions;
	}

	@Override
	public Tristate getPermissionValue(String permission) {
		Boolean value = permissions.get(permission.toLowerCase(Locale.ROOT));
		return value == null ? fallback.getPermissionValue(permission) : Tristate.fromBoolean(value);
	}
}
