package de.manator.mypermissions.web;

import static de.manator.mypermissions.web.Components.path;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import de.manator.mypermissions.MyPermissions;
import de.manator.mypermissions.commands.Arguments;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.platform.PlatformPlayer;
import de.manator.mypermissions.players.PlayerData.Kind;
import de.manator.mypermissions.players.PlayerHandler;
import de.manator.mypermissions.text.ChatColor;

/**
 * Builds the pages of the web interface
 */
class Pages {

    /**
     * The main menu with paths and labels
     */
    private static final List<Map.Entry<String, String>> MENU = List.of(Map.entry("/", "Overview"), Map.entry("/groups", "Groups"),
            Map.entry("/players", "Players"), Map.entry("/manage", "Settings"));

    /**
     * How many players are on one page
     */
    private static final int PAGE_SIZE = 50;

    /**
     * How many players the page of a group shows
     */
    private static final int MEMBERS = 10;

    private static final int SUGGESTIONS = 20;

    private final MyPermissions core;

    Pages(MyPermissions core) {
        this.core = core;
    }

    Page overview() {
        List<String> online = core.getPlatform().getOnlinePlayers().stream().map(PlatformPlayer::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        Group defaultGroup = core.getGroupHandler().getDefault();
        return new Page("Overview", "/", Template.render("pages/overview",
                "heading", Components.heading("Overview"),
                "online", online.size(),
                "slots", core.getPlatform().getMaxPlayers(),
                "known", core.getPlayerHandler().getPlayers().size(),
                "players", Html.join(
                        Components.rows(online.subList(0, Math.min(PAGE_SIZE, online.size())), this::playerRow, "Nobody is online."),
                        online.size() > PAGE_SIZE ? Components.more("/players", "Show all players") : Html.EMPTY),
                "groups", Components.rows(groups(), this::groupRow, "There are no groups yet. Create one on the page Groups."),
                "default", defaultGroup == null ? "New players join no group, because no default group is set."
                        : "New players join the group " + defaultGroup.getName() + "."));
    }

    Page groupList() {
        return new Page("Groups", "/groups", Template.render("pages/list",
                "heading", Components.heading("Groups", Components.buttonLink("Create group", "/create-group")),
                "lead", "Highest rank first. Players in several groups show the prefix and suffix of the highest one.",
                "filter", Components.filter("Search groups"),
                "rows", Components.rows(groups(), this::groupRow, "There are no groups yet. Create the first one."),
                "pager", Html.EMPTY));
    }

    /**
     * The players, optionally only those of a group or with a text in their name
     */
    Page playerList(Form query) {
        String text = query.text("q").trim();
        Group group = core.getGroupHandler().getGroup(query.text("group"));
        List<String> players = findPlayers(text, group);

        int pages = Math.max(1, (players.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.clamp(query.number("page", 1), 1, pages);
        List<String> visible = players.subList((page - 1) * PAGE_SIZE, Math.min(page * PAGE_SIZE, players.size()));

        String groupName = group == null ? "" : group.getName();
        List<String> choices = new ArrayList<>(List.of(""));
        groups().forEach(g -> choices.add(g.getName()));
        Html search = Template.render("components/player-search",
                "text", Components.input("q", "search", "Name", "", text, Map.of()),
                "group", Components.select("group", "Group", "", choices, name -> name, name -> name.isEmpty() ? "All groups" : name, groupName));

        return new Page("Players", "/players", Template.render("pages/list",
                "heading", Components.heading("Players"),
                "lead", players.size() + (players.size() == 1 ? " player" : " players"),
                "filter", search,
                "rows", Components.rows(visible, this::playerRowWithStatus, core.getPlayerHandler().getPlayers().isEmpty()
                        ? "Nobody has joined the server yet." : "No player matches. Try a shorter name or all groups."),
                "pager", Components.pager(page, pages, number -> "/players?q=" + encode(text) + "&group=" + encode(groupName) + "&page=" + number)));
    }

    /**
     * Gets the names of the first players that match a text, for suggestions while typing
     */
    List<String> suggestPlayers(String text) {
        return findPlayers(text.trim(), null).stream().limit(SUGGESTIONS).toList();
    }

    /**
     * Gets the permissions of the server with their descriptions
     *
     * @param text Only gets the first ones that contain it, or all if it is empty
     */
    Map<String, String> suggestPermissions(String text) {
        Map<String, String> known = core.getPlatform().getKnownPermissions();
        if (text.isBlank()) {
            return known;
        }
        String part = text.trim().toLowerCase(Locale.ROOT);
        Map<String, String> found = new LinkedHashMap<>();
        known.entrySet().stream().filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains(part)).limit(SUGGESTIONS)
                .forEach(entry -> found.put(entry.getKey(), entry.getValue()));
        return found;
    }

    private List<String> findPlayers(String text, Group group) {
        PlayerHandler ph = core.getPlayerHandler();
        String part = text.toLowerCase(Locale.ROOT);
        return (group == null ? ph.getPlayers() : ph.getPlayers(group)).stream()
                .filter(name -> name.toLowerCase(Locale.ROOT).contains(part)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    Page group(Group g) {
        GroupHandler gh = core.getGroupHandler();
        String name = g.getName();
        List<String> members = core.getPlayerHandler().getPlayers(g);

        List<Group> ancestors = g.getLineage().reversed().stream().skip(1).toList();

        Html permissions = Components.panel("Permissions", Components.permissionForm(path("groups", name, "permissions"),
                ancestors.isEmpty() ? "" : "Also has the permissions of " + names(ancestors) + ", unless you set them differently here.",
                gh.getPermissions(g), gh.getNegatedPermissions(g), Map.of(), Map.of()));

        Html settings = Components.panel("Settings", Components.form(path("groups", name, "settings"), "Save settings",
                Template.render("components/preview", "text", "Players of this group look like this:", "name-tag", groupTag(g)),
                Components.input("group-prefix", "text", "Prefix", "", editable(g.getPrefix()),
                        previewed("prefix", g.getShownPrefix())),
                Components.input("group-suffix", "text", "Suffix", "", editable(g.getSuffix()),
                        previewed("suffix", g.getShownSuffix())),
                Components.input("group-rank", "number", "Rank", core.getConfigFile().isRankDecisive()
                        ? "The highest rank decides on permissions, prefix and suffix" : "The highest rank decides on prefix and suffix", g.getRank(), Map.of()),
                Components.check("group-default", "Default group", "Players join it automatically, those who are online immediately", isDefault(g)),
                Components.check("group-op", "OP", "All players of the group become operators", g.isOp())));

        List<Group> children = gh.getChildren(g);
        List<String> parents = new ArrayList<>(List.of(""));
        groups().stream().filter(other -> !other.getLineage().contains(g)).forEach(other -> parents.add(other.getName()));
        Html inheritance = Components.panel("Inheritance",
                Components.form(path("groups", name, "parent"), "Save inheritance",
                        Components.select("parent", "Inherits from", "Permissions, and prefix and suffix if this group has none. Not rank and OP.",
                                parents, value -> value, value -> value.isEmpty() ? "No group" : value,
                                g.getParent() == null ? "" : g.getParent().getName())),
                ancestors.isEmpty() ? Html.EMPTY : Components.rows(ancestors, this::ancestorRow, ""),
                Components.note(children.isEmpty() ? "" : "Passed on to " + names(children) + "."));

        Html players = Components.panel("Players: " + members.size(),
                Components.form(path("groups", name, "add-player"), "Add player",
                        Components.input("player-name", "text", "Player", "", "", Map.of("required", "", "autocomplete", "off", "data-suggest", "/api/players")),
                        Components.duration("duration")),
                Components.rows(members.subList(0, Math.min(MEMBERS, members.size())),
                        player -> Components.item(Components.avatar(player), path("players", player), player, end(player, Kind.GROUP, name),
                                Components.itemAction(path("groups", name, "remove-player"), "player-name", player, "Remove")),
                        "Nobody is in this group yet."),
                members.size() > MEMBERS ? Components.more("/players?group=" + encode(name), "Show all " + members.size() + " players") : Html.EMPTY);

        Html delete = Components.panel("Delete group", Components.dangerForm(path("groups", name, "delete"), "Delete group",
                "Delete the group " + name + "? This can't be undone."
                        + (children.isEmpty() ? "" : " These groups lose what they inherit from it: " + names(children) + ".")));

        return new Page(name, "/groups", Template.render("pages/manage",
                "heading", Components.heading(name),
                "first", permissions,
                "second", Html.join(settings, inheritance, players, delete)));
    }

    Page player(String player) {
        PlayerHandler ph = core.getPlayerHandler();
        List<ChatColor> colors = Arrays.stream(ChatColor.values()).filter(color -> color.isColor() || color == ChatColor.RESET).toList();

        Html permissions = Components.panel("Permissions", Components.permissionForm(path("players", player, "permissions"),
                "These permissions are stronger than those of the groups.", ph.getPermissions(player), ph.getNegatedPermissions(player),
                ends(player, Kind.PERMISSION), ends(player, Kind.NEGATION)));

        Html temporary = Components.panel("Add a permission for some time", Components.form(path("players", player, "add-permission"), "Add permission",
                Components.input("permission", "text", "Permission", "", "",
                        Map.of("required", "", "autocomplete", "off", "spellcheck", "false", "data-suggest", "/api/permissions")),
                Components.select("effect", "Effect", "", List.of("allow", "deny"), value -> value, value -> value.equals("allow") ? "Allow" : "Deny", ""),
                Components.duration("permission-duration")));

        List<String> memberOf = ph.getGroups(player);
        List<Group> own = groups().stream().filter(g -> memberOf.contains(g.getName())).toList();
        // The time can be extended
        List<String> others = groups().stream().filter(g -> !own.contains(g) || !end(player, Kind.GROUP, g.getName()).isEmpty())
                .map(Group::getName).toList();
        Html groups = Components.panel("Groups",
                Components.rows(own, g -> Components.item(Components.rank(g.getRank()), path("groups", g.getName()), g.getName(),
                        end(player, Kind.GROUP, g.getName()), Components.itemAction(path("players", player, "remove-group"), "group", g.getName(), "Remove")),
                        player + " is in no group."),
                others.isEmpty() ? Html.EMPTY : Components.form(path("players", player, "add-group"), "Add to group",
                        Components.select("group", "Group", "", others, name -> name, name -> name, ""),
                        Components.duration("duration")));

        Html settings = Components.panel("Settings", Components.form(path("players", player, "settings"), "Save settings",
                Template.render("components/preview", "text", player + " looks like this:", "name-tag", playerTag(player)),
                Components.select("name-color", "Name color", own.isEmpty() ? "Only shows for players in a group" : "", colors,
                        color -> String.valueOf(color.getChar()), Pages::label, String.valueOf(ph.getPlayerNameColor(player).getChar()),
                        own.isEmpty() ? Map.of() : Map.of("data-preview", "color")),
                Components.check("exclude", "Keep out of the default group", "The player doesn't join it automatically", ph.isExcluded(player))));

        return new Page(player, "/players", Template.render("pages/manage",
                "heading", Components.heading(player, Components.avatar(player)),
                "first", Html.join(permissions, temporary),
                "second", Html.join(groups, settings)));
    }

    Page createGroup() {
        List<String> templates = new ArrayList<>(List.of(""));
        groups().forEach(g -> templates.add(g.getName()));
        return new Page("Create group", "/groups", Template.render("pages/single",
                "heading", Components.heading("Create group"),
                "content", Components.form("/create-group", "Create group",
                        Components.input("new-group-name", "text", "Name", "Letters, digits, _ and -", "",
                                Map.of("required", "", "autofocus", "", "autocomplete", "off", "pattern", "[\\p{L}\\p{N}_\\-]+",
                                        "title", "Only letters, digits, _ and -")),
                        Components.select("new-group-super", "Copy from", "Takes over the permissions and the rank once", templates,
                                name -> name, name -> name.isEmpty() ? "No group" : name, ""))));
    }

    Page settings() {
        return new Page("Settings", "/manage", Template.render("pages/manage",
                "heading", Components.heading("Settings"),
                "first", Components.panel("Names", Components.form("/settings", "Save settings",
                        Components.check("prefix-space", "Space after the prefix", "", core.getConfigFile().isPrefixSpaceEnabled()),
                        Components.check("suffix-space", "Space before the suffix", "", core.getConfigFile().isSuffixSpaceEnabled()))),
                "second", Components.panel("Reload", Components.form("/settings/reload", "Reload groups and players",
                        new Html(core.getConfigFile().isDatabaseEnabled()
                                ? "<p>Needed after editing the config.yml by hand. Changes in the database are loaded automatically.</p>"
                                : "<p>Needed after editing the files of the plugin by hand.</p>")))));
    }

    Page login() {
        return new Page("Log in", null, Template.render("pages/single",
                "heading", Components.heading("Log in"),
                "content", Components.form("/login", "Log in",
                        Components.input("username", "text", "User name", "", "", Map.of("required", "", "autofocus", "", "autocomplete", "username")),
                        Components.input("password", "password", "Password", "Both are in the config.yml of MyPermissions", "",
                                Map.of("required", "", "autocomplete", "current-password")))));
    }

    Page notFound() {
        return new Page("Page not found", "", Template.render("pages/single",
                "heading", Components.heading("Page not found"),
                "content", new Html("<p>The page, group or player doesn't exist. It may have been deleted.</p>")));
    }

    /**
     * Replaces all pages as long as groups and players can't be loaded
     */
    Page notReady() {
        List<String> errors = core.getGroupHandler().getLoadErrors();
        return new Page("Groups and players can't be loaded", "", Template.render("pages/single",
                "heading", Components.heading("Groups and players can't be loaded"),
                "content", Html.join(
                        Components.notice(Notice.error(errors.isEmpty() ? "The console of the server shows the reason." : String.join(" ", errors))),
                        new Html("<p>Nobody can join until it works. Check if the database is running, and its address, user and password "
                                + "in the config.yml. After changing the config.yml, restart the server.</p>"),
                        Components.note("MyPermissions keeps trying. This page updates itself."))));
    }

    // Parts that need data of the plugin

    /**
     * Gets all groups, the highest rank first
     */
    private List<Group> groups() {
        return core.getGroupHandler().getGroups().stream()
                .sorted(Comparator.comparingInt(Group::getRank).reversed().thenComparing(Group::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Html groupRow(Group g) {
        return Components.row(path("groups", g.getName()), Components.rank(g.getRank()), g.getName(), groupTag(g),
                isDefault(g) ? Components.badge("Default") : Html.EMPTY, g.isOp() ? Components.badge("OP") : Html.EMPTY);
    }

    /**
     * A group from which another one inherits
     */
    private Html ancestorRow(Group g) {
        GroupHandler gh = core.getGroupHandler();
        return Components.row(path("groups", g.getName()), Components.rank(g.getRank()), g.getName(),
                Components.note(gh.getPermissions(g).size() + " allowed, " + gh.getNegatedPermissions(g).size() + " denied"));
    }

    private Html playerRow(String player) {
        return Components.row(path("players", player), Components.avatar(player), player, playerTag(player));
    }

    /**
     * A row for lists that also have offline players
     */
    private Html playerRowWithStatus(String player) {
        return Components.row(path("players", player), Components.avatar(player), player, playerTag(player),
                core.getPlatform().getOnlinePlayer(player) != null ? Components.badge("Online") : Html.EMPTY);
    }

    private Html groupTag(Group g) {
        return nameTag(g, "Player", ChatColor.WHITE);
    }

    /**
     * Shows a player with the prefix and suffix of the highest group, as in the game
     */
    private Html playerTag(String player) {
        PlayerHandler ph = core.getPlayerHandler();
        Group highest = null;
        for (String name : ph.getGroups(player)) {
            Group g = core.getGroupHandler().getGroup(name);
            if (g != null && (highest == null || highest.getRank() < g.getRank())) {
                highest = g;
            }
        }
        // Without a group, the plugin leaves the name as it is
        return nameTag(highest, player, highest == null ? ChatColor.WHITE : ph.getPlayerNameColor(player));
    }

    private Html nameTag(Group g, String player, ChatColor color) {
        return Components.nameTag(new NameTag(g == null ? "" : nonNull(g.getShownPrefix()), player, color,
                g == null ? "" : nonNull(g.getShownSuffix()),
                core.getConfigFile().isPrefixSpaceEnabled(), core.getConfigFile().isSuffixSpaceEnabled()));
    }

    /**
     * Lets a field for the prefix or suffix update the preview. If it is empty, it shows what the group inherits.
     */
    private static Map<String, String> previewed(String part, String shown) {
        return Map.of("data-preview", part, "placeholder", editable(shown));
    }

    /**
     * Tells when something of a player ends
     *
     * @return For example "until 2027-01-31 12:00, 29d 3h left", empty if it is permanent
     */
    private String end(String player, Kind kind, String value) {
        return Arguments.describeEnd(core.getPlayerHandler().getData(player).getExpiry(kind, value)).replaceAll("^ \\(|\\)$", "");
    }

    /**
     * Gets everything in one of the lists of a player that is not permanent, and when it ends
     */
    private Map<String, String> ends(String player, Kind kind) {
        Map<String, String> ends = new TreeMap<>();
        for (String value : core.getPlayerHandler().getData(player).get(kind)) {
            String end = end(player, kind, value);
            if (!end.isEmpty()) {
                ends.put(value, end);
            }
        }
        return ends;
    }

    private static String names(List<Group> groups) {
        return String.join(", ", groups.stream().map(Group::getName).toList());
    }

    /**
     * Gets a prefix or suffix like it is typed, with & for colors
     */
    private static String editable(String text) {
        return text == null ? "" : text.replace(ChatColor.COLOR_CHAR, '&');
    }

    private boolean isDefault(Group g) {
        Group defaultGroup = core.getGroupHandler().getDefault();
        return defaultGroup != null && defaultGroup.getName().equals(g.getName());
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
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

    /**
     * Puts a page into its frame
     *
     * @param notice Is shown above the page, can be null
     */
    static String render(Page page, Notice notice) {
        Html menu = Html.EMPTY;
        Html logOut = Html.EMPTY;
        if (page.current() != null) {
            Html links = Html.each(MENU, item -> Template.render("components/nav-link", "href", item.getKey(), "label", item.getValue(),
                    "current", item.getKey().equals(page.current()) ? Html.attributes(Map.of("aria-current", "page")) : Html.EMPTY));
            menu = Template.render("components/nav", "links", links);
            logOut = Template.render("components/log-out");
        }
        return Template.render("layout", "title", page.title(), "nav", menu, "log-out", logOut,
                "notice", notice == null ? Html.EMPTY : Components.notice(notice), "main", page.content()).markup();
    }
}
