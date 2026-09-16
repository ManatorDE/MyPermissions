package de.manator.mypermissions.core.models;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

/**
 * Represents a group in the permissions system.
 * A group can have a name, prefix, suffix, and associated permissions.
 */
@Getter
@Setter
@AllArgsConstructor
public class Group {
    /**
     * The name of the group.
     */
    private String name;

    /**
     * The prefix assigned to users or entities belonging to this group.
     */
    private String prefix;

    /**
     * The suffix assigned to users or entities belonging to this group.
     */
    private String suffix;

    /**
     * A set of permissions associated with this group.
     */
    private Set<Permission> permissions;

    /**
     * The super group that this group inherits from.
     */
    private Group superGroup;

    /**
     * The rank assigned to a group
     */
    private int rank;

    /**
     * The op state of the group
     */
    private boolean op;

    /**
     * Constructs a new group with the given name.
     *
     * @param name the name of the group
     */
    public Group(String name) {
        this(name, null);
    }

    public Group(String name, Group superGroup) {
        this(name, null, null, new HashSet<>(), superGroup, 0, false);
    }

    /**
     * Adds a permission to this group.
     *
     * @param perm the permission to add
     * @return true if the permission was added successfully, false otherwise
     */
    public boolean addPermission(Permission perm) {
        return permissions != null && permissions.add(perm);
    }

    /**
     * Removes a permission from this group.
     *
     * @param perm the permission to remove
     * @return true if the permission was removed successfully, false otherwise
     */
    public boolean removePermission(Permission perm) {
        return permissions != null && permissions.remove(perm);
    }

    /**
     * Removes the prefix of this group.
     *
     * @return true if a prefix was present and has been removed, false otherwise
     */
    public boolean removePrefix() {
        if(this.prefix == null) return false;
        this.setPrefix(null);
        return true;
    }

    /**
     * Removes the suffix of this group.
     *
     * @return true if a suffix was present and has been removed, false otherwise
     */
    public boolean removeSuffix() {
        if(this.suffix == null) return false;
        this.setSuffix(null);
        return true;
    }
}