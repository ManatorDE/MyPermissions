package de.manator.mypermissions.storage;

import java.util.List;
import java.util.Map;

/**
 * All groups of a storage
 * @author ManatorDE
 * @param groups The groups
 * @param broken The names of all groups that can't be read, with the reasons
 * @param defaultGroup The name of the default group or null
 */
public record SavedGroups(List<GroupData> groups, Map<String, String> broken, String defaultGroup) {
}
