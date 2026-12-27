package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.Components.path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;

/**
 * Builds the pages of the web interface
 */
class Pages {

    /**
     * The main menu with paths and labels
     */
    private static final List<Map.Entry<String, String>> MENU = List.of(Map.entry("/", "Overview"), Map.entry("/groups", "Groups"),
            Map.entry("/players", "Players"), Map.entry("/manage", "Settings"));

    private final Main main;

    Pages(Main main) {
        this.main = main;
    }

    String overview() {
        List<String> online = Bukkit.getOnlinePlayers().stream().map(Player::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        Group defaultGroup = main.getGroupHandler().getDefault();
        return page("Overview", "/", Template.render("pages/overview",
                "heading", Components.heading("Overview"),
                "online", online.size(),
                "slots", Bukkit.getMaxPlayers(),
                "known", main.getPlayerHandler().getPlayers().size(),
                "players", Components.rows(online, this::playerRow, "Nobody is online."),
                "groups", Components.rows(groups(), this::groupRow, "There are no groups yet. Create one on the page Groups."),
                "default", defaultGroup == null ? "New players join no group, because no default group is set."
                        : "New players join the group " + defaultGroup.getName() + "."));
    }

    String groupList() {
        return page("Groups", "/groups", Template.render("pages/list",
                "heading", Components.heading("Groups", Components.buttonLink("Create group", "/create-group")),
                "lead", "Highest rank first. Players in several groups show the prefix and suffix of the highest one.",
                "filter", Components.filter("Search groups"),
                "rows", Components.rows(groups(), this::groupRow, "There are no groups yet. Create the first one.")));
    }

    String playerList() {
        List<String> players = new ArrayList<>(main.getPlayerHandler().getPlayers());
        players.sort(String.CASE_INSENSITIVE_ORDER);
        return page("Players", "/players", Template.render("pages/list",
                "heading", Components.heading("Players"),
                "lead", "Everyone who has joined the server.",
                "filter", Components.filter("Search players"),
                "rows", Components.rows(players, this::playerRow, "Nobody has joined the server yet.")));
    }

    String group(Group g) {
        GroupHandler gh = main.getGroupHandler();
        PlayerHandler ph = main.getPlayerHandler();
        String name = g.getName();

        List<String> members = new ArrayList<>();
        List<String> others = new ArrayList<>();
        ph.getPlayers().stream().sorted(String.CASE_INSENSITIVE_ORDER)
                .forEach(player -> (ph.getGroups(player).contains(name) ? members : others).add(player));

        Html permissions = Components.panel("Permissions", Components.form(path("groups", name, "permissions"), "Save allowed permissions",
                Components.textarea("group-permissions", "Allowed", "One permission per line", gh.getPermissions(g))),
                Components.form(path("groups", name, "negated-permissions"), "Save denied permissions",
                        Components.textarea("group-negated-permissions", "Denied", "One permission per line. Denied is stronger than allowed.",
                                gh.getNegatedPermissions(g))));

        Html settings = Components.panel("Settings", Components.form(path("groups", name, "settings"), "Save settings",
                Components.input("group-prefix", "text", "Prefix", "", nonNull(g.getPrefix()), Map.of()),
                Components.input("group-suffix", "text", "Suffix", "", nonNull(g.getSuffix()), Map.of()),
                Components.input("group-rank", "number", "Rank", "The highest rank decides on prefix and suffix", g.getRank(), Map.of()),
                Components.check("group-default", "Default group", "New players join it automatically", isDefault(g)),
                Components.check("group-op", "OP", "All players of the group become operators", g.isOp())));

        Html players = Components.panel("Players: " + members.size(),
                Components.form(path("groups", name, "add-player"), "Add player", playerSelect("player-name", "Add", others)),
                Components.form(path("groups", name, "remove-player"), "Remove player", playerSelect("remove-player-name", "Remove", members)));

        Html delete = Components.panel("Delete group", Components.dangerForm(path("groups", name, "delete"), "Delete group",
                "Delete the group " + name + "? This can't be undone."));

        return page(name, "/groups", Template.render("pages/manage",
                "heading", Components.heading(name, groupTag(g)),
                "first", permissions,
                "second", Html.join(settings, players, delete)));
    }

    String player(String player) {
        PlayerHandler ph = main.getPlayerHandler();
        List<ChatColor> colors = Arrays.stream(ChatColor.values()).filter(color -> color.isColor() || color == ChatColor.RESET).toList();

        Html permissions = Components.panel("Permissions", Components.form(path("players", player, "permissions"), "Save allowed permissions",
                Components.textarea("player-permissions", "Allowed", "One permission per line. They are stronger than those of the groups.",
                        ph.getPermissions(player))),
                Components.form(path("players", player, "negated-permissions"), "Save denied permissions",
                        Components.textarea("player-negated-permissions", "Denied", "One permission per line. Denied is stronger than allowed.",
                                ph.getNegatedPermissions(player))));

        Html color = Components.panel("Name", Components.form(path("players", player, "name-color"), "Save color",
                Components.select("name-color", "Name color", "", colors, c -> String.valueOf(c.getChar()), Pages::label,
                        String.valueOf(ph.getPlayerNameColor(player).getChar()))));

        return page(player, "/players", Template.render("pages/manage",
                "heading", Components.heading(player, Components.avatar(player)),
                "first", permissions,
                "second", color));
    }

    String createGroup() {
        List<String> templates = new ArrayList<>(List.of(""));
        groups().forEach(g -> templates.add(g.getName()));
        return page("Create group", "/groups", Template.render("pages/single",
                "heading", Components.heading("Create group"),
                "content", Components.form("/create-group", "Create group",
                        Components.input("new-group-name", "text", "Name", "Letters, digits, _ and -", "",
                                Map.of("required", "", "autofocus", "", "autocomplete", "off")),
                        Components.select("new-group-super", "Copy from", "Takes over the allowed permissions and the rank once", templates,
                                name -> name, name -> name.isEmpty() ? "No group" : name, ""))));
    }

    String settings() {
        return page("Settings", "/manage", Template.render("pages/manage",
                "heading", Components.heading("Settings"),
                "first", Components.panel("Names", Components.form("/settings", "Save settings",
                        Components.check("prefix-space", "Space after the prefix", "", main.getConfigFile().isPrefixSpaceEnabled()),
                        Components.check("suffix-space", "Space before the suffix", "", main.getConfigFile().isSuffixSpaceEnabled()))),
                "second", Components.panel("Files", Components.form("/settings/reload", "Reload groups and players",
                        new Html("<p>Needed after editing the files of the plugin by hand.</p>")))));
    }

    String login() {
        return layout("Log in", Html.EMPTY, Template.render("pages/single",
                "heading", Components.heading("Log in"),
                "content", Components.form("/login", "Log in",
                        Components.input("username", "text", "User name", "", "", Map.of("required", "", "autofocus", "", "autocomplete", "username")),
                        Components.input("password", "password", "Password", "Both are in the config.yml of MyPermissions", "",
                                Map.of("required", "", "autocomplete", "current-password")))));
    }

    String notFound() {
        return page("Page not found", "", Template.render("pages/single",
                "heading", Components.heading("Page not found"),
                "content", new Html("<p>The page, group or player doesn't exist. It may have been deleted.</p>")));
    }

    // Parts that need data of the plugin

    /**
     * Gets all groups, the highest rank first
     */
    private List<Group> groups() {
        return main.getGroupHandler().getGroups().stream()
                .sorted(Comparator.comparingInt(Group::getRank).reversed().thenComparing(Group::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Html groupRow(Group g) {
        return Components.row(path("groups", g.getName()), Components.rank(g.getRank()), g.getName(), groupTag(g),
                isDefault(g) ? Components.badge("Default") : Html.EMPTY, g.isOp() ? Components.badge("OP") : Html.EMPTY);
    }

    private Html playerRow(String player) {
        return Components.row(path("players", player), Components.avatar(player), player);
    }

    private Html groupTag(Group g) {
        String prefixSpace = g.getPrefix() != null && main.getConfigFile().isPrefixSpaceEnabled() ? " " : "";
        String suffixSpace = g.getSuffix() != null && main.getConfigFile().isSuffixSpaceEnabled() ? " " : "";
        return Components.nameTag(nonNull(g.getPrefix()) + prefixSpace, "Player", ChatColor.WHITE, suffixSpace + nonNull(g.getSuffix()));
    }

    private boolean isDefault(Group g) {
        Group defaultGroup = main.getGroupHandler().getDefault();
        return defaultGroup != null && defaultGroup.getName().equals(g.getName());
    }

    private static Html playerSelect(String id, String label, List<String> players) {
        return Components.select(id, label, "", players, name -> name, name -> name, "");
    }

    /**
     * Turns DARK_RED into "Dark red"
     */
    private static String label(ChatColor color) {
        String name = color.name().replace('_', ' ');
        return color == ChatColor.RESET ? "None" : name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }

    // Layout

    private static String page(String title, String current, Html content) {
        Html links = Html.each(MENU, item -> Template.render("components/nav-link", "href", item.getKey(), "label", item.getValue(),
                "current", item.getKey().equals(current) ? Html.attributes(Map.of("aria-current", "page")) : Html.EMPTY));
        return layout(title, Template.render("components/nav", "links", links), content);
    }

    private static String layout(String title, Html nav, Html content) {
        return Template.render("layout", "title", title, "nav", nav, "main", content).markup();
    }
}
