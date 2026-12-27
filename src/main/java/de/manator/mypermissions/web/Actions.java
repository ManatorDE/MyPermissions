package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.Components.path;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * Handles the forms of the web interface
 */
class Actions {

    /**
     * What happens after a form was sent
     *
     * @param target The page to show
     * @param notice Tells the user the result
     */
    record Result(String target, Notice notice) {
    }

    private final Main main;

    Actions(Main main) {
        this.main = main;
    }

    /**
     * Handles a form
     *
     * @return The result or null if the form, group or player doesn't exist
     */
    Result handle(String path, Form form) {
        switch (path) {
            case "/create-group" -> {
                return createGroup(form);
            }
            case "/settings" -> {
                main.getConfigFile().setPrefixSpaceEnabled(form.isChecked("prefix-space"));
                main.getConfigFile().setSuffixSpaceEnabled(form.isChecked("suffix-space"));
                main.reloadPlayers();
                return new Result("/manage", Notice.success("Settings saved."));
            }
            case "/settings/reload" -> {
                main.getPlayerHandler().reload();
                boolean loaded = main.getGroupHandler().loadGroups();
                main.reloadPlayers();
                return new Result("/manage", loaded ? Notice.success("Groups and players reloaded.")
                        : Notice.error("The groups were not reloaded, because these files have mistakes: "
                                + String.join(", ", main.getGroupHandler().getLoadErrors())));
            }
            default -> {
                // A form of a group or player
            }
        }

        String[] parts = path.split("/");
        if (parts.length != 4) {
            return null;
        }
        Group group = parts[1].equals("groups") ? main.getGroupHandler().getGroup(parts[2]) : null;
        if (group != null) {
            return handleGroup(group, parts[3], form);
        }
        if (parts[1].equals("players") && main.getPlayerHandler().isKnown(parts[2])) {
            return handlePlayer(parts[2], parts[3], form);
        }
        return null;
    }

    private Result createGroup(Form form) {
        GroupHandler gh = main.getGroupHandler();
        String name = form.text("new-group-name").trim();
        String superName = form.text("new-group-super");

        String error = null;
        if (!GroupHandler.isValidName(name)) {
            error = "Names of groups can only contain letters, digits, _ and -.";
        } else if (gh.getGroup(name) != null) {
            error = "There is already a group with the name " + name + ".";
        } else if (!(superName.isEmpty() ? gh.addGroup(name) : gh.addGroup(name, gh.getGroup(superName)))) {
            error = "The group " + name + " could not be created.";
        }
        if (error != null) {
            return new Result("/create-group", Notice.error(error));
        }
        Bukkit.getScheduler().runTask(main, () -> main.getConfigs().updateGroups());
        return new Result(path("groups", name), Notice.success("Group " + name + " created."));
    }

    private Result handleGroup(Group g, String action, Form form) {
        GroupHandler gh = main.getGroupHandler();
        PlayerHandler ph = main.getPlayerHandler();
        Notice notice;
        switch (action) {
            case "settings" -> notice = saveGroupSettings(g, form);
            case "permissions" -> notice = saved(form.has("group-permissions")
                    && gh.setPermissions(form.lines("group-permissions"), g));
            case "negated-permissions" -> notice = saved(form.has("group-negated-permissions")
                    && gh.setNegatedPermissions(form.lines("group-negated-permissions"), g));
            case "add-player" -> {
                String player = form.text("player-name");
                notice = ph.isKnown(player) && ph.addGroup(g, player)
                        ? Notice.success(player + " is now in the group " + g.getName() + ".")
                        : Notice.error("Could not add " + player + ". The player is unknown or already in the group.");
            }
            case "remove-player" -> {
                String player = form.text("remove-player-name");
                notice = ph.isKnown(player) && ph.removeGroup(g, player)
                        ? Notice.success(player + " is no longer in the group " + g.getName() + ".")
                        : Notice.error("Could not remove " + player + ". The player is unknown or not in the group.");
            }
            case "delete" -> {
                gh.deleteGroup(g);
                Bukkit.getScheduler().runTask(main, () -> main.groupDeleted(g));
                return new Result("/groups", Notice.success("Group " + g.getName() + " deleted."));
            }
            default -> {
                return null;
            }
        }
        main.reloadPlayers();
        return new Result(path("groups", g.getName()), notice);
    }

    /**
     * Saves the settings through the GroupHandler, so they are written to the group files as well
     */
    private Notice saveGroupSettings(Group g, Form form) {
        GroupHandler gh = main.getGroupHandler();
        int rank;
        try {
            rank = Integer.parseInt(form.text("group-rank").trim());
        } catch (NumberFormatException e) {
            return Notice.error("Nothing was saved, because the rank is not a whole number.");
        }
        gh.setRank(g, rank);
        gh.setOp(g, form.isChecked("group-op"));

        Group defaultGroup = gh.getDefault();
        if (form.isChecked("group-default")) {
            gh.setDefault(g);
        } else if (defaultGroup != null && defaultGroup.getName().equals(g.getName())) {
            gh.removeDefault();
        }

        String prefix = form.text("group-prefix");
        if (prefix.isBlank()) {
            gh.deletePrefix(g);
        } else {
            gh.setPrefix(g, prefix);
        }
        String suffix = form.text("group-suffix");
        if (suffix.isBlank()) {
            gh.deleteSuffix(g);
        } else {
            gh.setSuffix(g, suffix);
        }
        return Notice.success("Settings saved.");
    }

    private Result handlePlayer(String player, String action, Form form) {
        PlayerHandler ph = main.getPlayerHandler();
        Notice notice;
        switch (action) {
            case "permissions" -> notice = saved(form.has("player-permissions")
                    && ph.setPermissions(form.lines("player-permissions"), player));
            case "negated-permissions" -> notice = saved(form.has("player-negated-permissions")
                    && ph.setNegatedPermissions(form.lines("player-negated-permissions"), player));
            case "name-color" -> {
                ChatColor color = form.text("name-color").length() == 1 ? ChatColor.getByChar(form.text("name-color")) : null;
                notice = color != null && ph.setPlayerNameColor(player, color)
                        ? Notice.success("Name color saved.") : Notice.error("The name color could not be saved.");
            }
            default -> {
                return null;
            }
        }
        main.reloadPlayers();
        return new Result(path("players", player), notice);
    }

    private static Notice saved(boolean saved) {
        return saved ? Notice.success("Permissions saved.") : Notice.error("The permissions could not be saved.");
    }
}
