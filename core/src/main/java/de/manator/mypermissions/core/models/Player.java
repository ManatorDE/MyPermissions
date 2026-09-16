package de.manator.mypermissions.core.models;

import de.manator.mypermissions.core.interfaces.Color;
import lombok.Getter;
import lombok.Setter;

import java.util.Set;

@Getter
@Setter
public class Player {
    private Set<Permission> permissions;
    private Color namecolor;

    public Player() {
        this.setNamecolor(null);
    }

    public boolean addPermission(Permission perm) {
        return permissions != null && permissions.add(perm);
    }

    public boolean removePermission(Permission perm) {
        return permissions != null && permissions.remove(perm);
    }
}
