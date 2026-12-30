package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.Components.path;

import java.time.Duration;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.Arguments;
import de.manator.mypermissions.commands.CommandFailedException;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerData;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.text.ChatColor;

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

    /**
     * How long the browser waits for a reload
     */
    private static final int RELOAD_SECONDS = 60;

    private static final String NOT_SAVED = "Some changes could not be saved. The console shows the reason.";

    private final MyPermissions core;

    Actions(MyPermissions core) {
        this.core = core;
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
                core.getConfigFile().setPrefixSpaceEnabled(form.isChecked("prefix-space"));
                core.getConfigFile().setSuffixSpaceEnabled(form.isChecked("suffix-space"));
                core.reloadPlayers();
                return new Result("/manage", Notice.success("Settings saved."));
            }
            case "/settings/reload" -> {
                return new Result("/manage", reload());
            }
            default -> {
                // A form of a group or player
            }
        }

        String[] parts = path.split("/");
        if (parts.length != 4) {
            return null;
        }
        Group group = parts[1].equals("groups") ? core.getGroupHandler().getGroup(parts[2]) : null;
        if (group != null) {
            return handleGroup(group, parts[3], form);
        }
        if (parts[1].equals("players") && core.getPlayerHandler().isKnown(parts[2])) {
            return handlePlayer(parts[2], parts[3], form);
        }
        return null;
    }

    /**
     * Reloads like the command does and waits for the result
     */
    private Notice reload() {
        CompletableFuture<Boolean> loaded = new CompletableFuture<>();
        if (!core.reload(loaded::complete)) {
            return Notice.error("Groups and players are already being reloaded. Try again in a moment.");
        }
        try {
            return loaded.get(RELOAD_SECONDS, TimeUnit.SECONDS) ? Notice.success("Groups and players reloaded.")
                    : Notice.error("Not everything was reloaded. " + String.join(" ", core.getGroupHandler().getLoadErrors()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            // It goes on in the background
        }
        return Notice.error("Reloading takes longer than usual. The console shows if something goes wrong.");
    }

    private Result createGroup(Form form) {
        GroupHandler gh = core.getGroupHandler();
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
        core.getPlatform().runOnMainThread(core.getPlatform()::groupsChanged);
        core.reloadPlayers();
        int players = core.getPlayerHandler().getPlayers(gh.getGroup(name)).size();
        return new Result(path("groups", name), Notice.success("Group " + name + " created." + (players == 0 ? ""
                : " Players who were in a deleted group with this name are in the new one now: " + players + ".")));
    }

    private Result handleGroup(Group g, String action, Form form) {
        GroupHandler gh = core.getGroupHandler();
        Notice notice;
        switch (action) {
            case "settings" -> notice = saveGroupSettings(g, form);
            case "permissions" -> notice = saved(form.has("allowed") && form.has("denied")
                    && gh.setPermissions(form.lines("allowed"), g) && gh.setNegatedPermissions(form.lines("denied"), g));
            case "parent" -> notice = setParent(g, form.text("parent"));
            case "add-player" -> notice = addPlayer(g, form.text("player-name").trim(), form.text("duration"));
            case "remove-player" -> notice = removePlayer(g, form.text("player-name"));
            case "delete" -> {
                if (!gh.deleteGroup(g)) {
                    notice = Notice.error("The group " + g.getName() + " could not be deleted. The console shows the reason.");
                    break;
                }
                core.getPlatform().runOnMainThread(() -> core.groupDeleted(g));
                return new Result("/groups", Notice.success("Group " + g.getName() + " deleted."));
            }
            default -> {
                return null;
            }
        }
        core.reloadPlayers();
        return new Result(path("groups", g.getName()), notice);
    }

    private Notice setParent(Group g, String name) {
        GroupHandler gh = core.getGroupHandler();
        Group parent = gh.getGroup(name);
        if (parent == null && !name.isEmpty()) {
            return Notice.error("The group " + name + " doesn't exist anymore.");
        } else if (!gh.setParent(g, parent)) {
            return Notice.error("Nothing was saved, because " + name + " already inherits from " + g.getName() + ".");
        }
        return Notice.success(g.getName() + (parent == null ? " no longer inherits from another group." : " now inherits from " + parent.getName() + "."));
    }

    /**
     * Saves the settings through the GroupHandler, so they are written to the group files as well
     */
    private Notice saveGroupSettings(Group g, Form form) {
        GroupHandler gh = core.getGroupHandler();
        int rank;
        try {
            rank = Integer.parseInt(form.text("group-rank").trim());
        } catch (NumberFormatException e) {
            return Notice.error("Nothing was saved, because the rank is not a whole number.");
        }
        boolean saved = gh.setRank(g, rank);
        saved &= gh.setOp(g, form.isChecked("group-op"));

        Group defaultGroup = gh.getDefault();
        boolean isDefault = defaultGroup != null && defaultGroup.getName().equals(g.getName());
        if (form.isChecked("group-default") && !isDefault) {
            saved &= core.setDefaultGroup(g);
        } else if (!form.isChecked("group-default") && isDefault) {
            saved &= gh.removeDefault();
        }

        String prefix = colored(form.text("group-prefix"));
        saved &= prefix.isBlank() ? gh.deletePrefix(g) : gh.setPrefix(g, prefix);
        String suffix = colored(form.text("group-suffix"));
        saved &= suffix.isBlank() ? gh.deleteSuffix(g) : gh.setSuffix(g, suffix);
        return saved ? Notice.success("Settings saved.") : Notice.error(NOT_SAVED);
    }

    private Result handlePlayer(String player, String action, Form form) {
        PlayerHandler ph = core.getPlayerHandler();
        Notice notice;
        switch (action) {
            case "permissions" -> notice = saved(form.has("allowed") && form.has("denied")
                    && ph.setPermissions(withoutEnded(form, "allowed", player, Kind.PERMISSION), player)
                    && ph.setNegatedPermissions(withoutEnded(form, "denied", player, Kind.NEGATION), player));
            case "add-permission" -> notice = addPermission(player, form);
            case "settings" -> {
                String code = form.text("name-color");
                ChatColor color = code.length() == 1 ? ChatColor.getByChar(code) : null;
                if (color == null || !ph.setPlayerNameColor(player, color)) {
                    notice = Notice.error("Nothing was saved, because the name color doesn't exist.");
                } else {
                    notice = ph.excludeFromDefault(player, form.isChecked("exclude")) ? Notice.success("Settings saved.") : Notice.error(NOT_SAVED);
                }
            }
            case "add-group" -> notice = addPlayer(core.getGroupHandler().getGroup(form.text("group")), player, form.text("duration"));
            case "remove-group" -> notice = removePlayer(core.getGroupHandler().getGroup(form.text("group")), player);
            default -> {
                return null;
            }
        }
        core.reloadPlayers();
        return new Result(path("players", player), notice);
    }

    /**
     * Gets the permissions of a form without those that were temporary when the page was opened and ended since
     * then. Otherwise, saving an old page would give them back forever.
     */
    private LinkedList<String> withoutEnded(Form form, String field, String player, Kind kind) {
        LinkedList<String> permissions = form.lines(field);
        List<String> ended = form.lines(field + "-temporary");
        ended.removeAll(core.getPlayerHandler().getData(player).get(kind));
        permissions.removeAll(ended);
        return permissions;
    }

    private Notice addPermission(String player, Form form) {
        String permission = form.text("permission").trim();
        Kind kind = form.text("effect").equals("deny") ? Kind.NEGATION : Kind.PERMISSION;
        if (permission.isEmpty() || permission.contains(" ")) {
            return Notice.error("Type a permission without spaces.");
        }
        String state = kind == Kind.PERMISSION ? "allowed" : "denied";
        Notice notice = give(player, kind, permission, form.text("permission-duration"),
                permission + " is already " + state + " for " + player + " without an end.",
                permission + " is now " + state + " for " + player);
        boolean denied = kind == Kind.PERMISSION && core.getPlayerHandler().getNegatedPermissions(player).contains(permission);
        return notice.error() || !denied ? notice
                : Notice.success(notice.text() + " It has no effect yet, because it is also denied.");
    }

    /**
     * Gives something to a player for some time, or forever if the duration is empty
     *
     * @param exists The error if the player already has it forever
     * @param given  The start of the answer if it worked
     */
    private Notice give(String player, Kind kind, String value, String duration, String exists, String given) {
        PlayerHandler ph = core.getPlayerHandler();
        Duration time;
        try {
            time = duration.isBlank() ? null : Arguments.DURATION.parser().parse(duration.trim());
        } catch (CommandFailedException e) {
            return Notice.error(ChatColor.stripColor(e.getMessage()));
        }
        if (!ph.give(player, kind, value, time)) {
            PlayerData data = ph.getData(player);
            return Notice.error(data.get(kind).contains(value) && data.getExpiry(kind, value) == null ? exists : "It could not be saved.");
        }
        return Notice.success(given + Arguments.describeEnd(ph.getData(player).getExpiry(kind, value)) + ".");
    }

    private Notice addPlayer(Group g, String name, String duration) {
        String player = core.getPlayerHandler().findPlayer(name);
        if (g == null) {
            return Notice.error("The group doesn't exist anymore.");
        } else if (player == null) {
            return Notice.error("There is no player " + name + ". Players have to join the server once.");
        }
        return give(player, Kind.GROUP, g.getName(), duration, player + " is already in the group " + g.getName() + " without an end.",
                player + " is now in the group " + g.getName());
    }

    private Notice removePlayer(Group g, String player) {
        PlayerHandler ph = core.getPlayerHandler();
        if (g == null || !ph.isKnown(player) || !ph.removeGroup(g, player)) {
            return Notice.error("Nothing changed, because " + player + " is not in the group.");
        }
        Group defaultGroup = core.getGroupHandler().getDefault();
        boolean returns = defaultGroup != null && defaultGroup.getName().equals(g.getName()) && !ph.isExcluded(player);
        return Notice.success(player + " is no longer in the group " + g.getName() + "." + (returns
                ? " It is the default group, so the next login adds the player again, unless you keep the player out of it." : ""));
    }

    private static Notice saved(boolean saved) {
        return saved ? Notice.success("Permissions saved.") : Notice.error("The permissions could not be saved.");
    }

    /**
     * Turns the & of colors into the character that the game needs, like the commands do
     */
    private static String colored(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
