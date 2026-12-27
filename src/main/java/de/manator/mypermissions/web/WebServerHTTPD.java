package de.manator.mypermissions.web;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;
import de.manator.mypermissions.groups.GroupHandler;
import de.manator.mypermissions.players.PlayerHandler;
import fi.iki.elonen.NanoHTTPD;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;

public class WebServerHTTPD extends NanoHTTPD {

    private static final String SESSION_COOKIE = "mypermissions_session";

    private static final String HTML = "text/html; charset=utf-8";

    private final Main main;

    /**
     * Only own files may be loaded, except for the heads of the players. This way, markup that
     * somehow gets into a page can't run scripts.
     */
    private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; script-src 'self'; style-src 'self'; "
            + "font-src 'self'; img-src 'self' https://cravatar.eu; connect-src 'self'; form-action 'self'; "
            + "base-uri 'none'; frame-ancestors 'none'";

    private final SessionStore sessions = new SessionStore();

    private final Pages pages;

    public WebServerHTTPD(Main main, int port) {
        super(port);
        this.main = main;
        this.pages = new Pages(main);
        try {
            start(SOCKET_READ_TIMEOUT, false);
            main.getLogger().info("Web interface started on port " + port);
        } catch (Exception e) {
            main.getLogger().severe("Could not start web interface on port " + port + ": " + e.getMessage());
        }
    }

    @Override
    public Response serve(IHTTPSession session) {
        Response response = handle(session);
        response.addHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        response.addHeader("X-Content-Type-Options", "nosniff");
        response.addHeader("Referrer-Policy", "same-origin");
        if (response.getHeader("Cache-Control") == null) {
            // Pages must not be readable with the back button after the session ended
            response.addHeader("Cache-Control", "no-store");
        }
        return response;
    }

    /**
     * An answer without content has to stay empty. Compressed, it would have a few bytes that the
     * browser takes for the start of the next answer.
     */
    @Override
    protected boolean useGzipWhenAccepted(Response r) {
        return r.getStatus() != Response.Status.NOT_MODIFIED && super.useGzipWhenAccepted(r);
    }

    /**
     * Handles every request. Only the login and the assets are reachable without a valid session,
     * so new pages are protected without any further check.
     */
    private Response handle(IHTTPSession session) {
        String path = normalize(session.getUri());
        boolean get = session.getMethod() == Method.GET;
        boolean post = session.getMethod() == Method.POST;

        Response asset = get ? Assets.serve(session, path) : null;
        if (asset != null) {
            return asset;
        }

        boolean loggedIn = sessions.isValid(session.getCookies().read(SESSION_COOKIE));
        if (path.equals("/login")) {
            if (loggedIn) {
                return redirect("/");
            }
            return post ? login(session) : page(pages.login());
        }
        if (!loggedIn) {
            Response response = redirect("/login");
            // The body of a rejected request is never read, so the connection can't be reused
            response.closeConnection(true);
            return response;
        }

        if (get) {
            return handleGet(path);
        } else if (post) {
            return handlePost(session, path);
        }
        return notFound();
    }

    private Response handleGet(String path) {
        switch (path) {
            case "/" -> {
                return page(pages.overview());
            }
            case "/groups" -> {
                return page(pages.groupList());
            }
            case "/players" -> {
                return page(pages.playerList());
            }
            case "/manage" -> {
                return page(pages.settings());
            }
            case "/create-group" -> {
                return page(pages.createGroup());
            }
        }
        String[] parts = path.split("/");
        if (parts.length >= 3 && parts[1].equals("players")) {
            return main.getPlayerHandler().getPlayers().contains(parts[2]) ? page(pages.player(parts[2])) : notFound();
        } else if (parts.length >= 3 && parts[1].equals("groups")) {
            Group g = main.getGroupHandler().getGroup(parts[2]);
            return g == null ? notFound() : page(pages.group(g));
        }
        return notFound();
    }

    private Response handlePost(IHTTPSession session, String path) {
        try {
            session.parseBody(new HashMap<>());
        } catch (IOException | ResponseException e) {
            main.getLogger().warning("Could not read web request: " + e.getMessage());
            Response response = newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Bad request");
            response.closeConnection(true);
            return response;
        }

        switch (path) {
            case "/create-group" -> {
                return createGroup(session);
            }
            case "/settings" -> {
                main.getConfigFile().setPrefixSpaceEnabled(isChecked(session, "prefix-space"));
                main.getConfigFile().setSuffixSpaceEnabled(isChecked(session, "suffix-space"));
                main.reloadPlayers();
                return page(pages.settings());
            }
            case "/settings/reload" -> {
                main.getPlayerHandler().reload();
                main.getGroupHandler().loadGroups();
                main.reloadPlayers();
                return page(pages.settings());
            }
        }

        String[] parts = path.split("/");
        if (parts.length == 4 && parts[1].equals("groups")) {
            Group g = main.getGroupHandler().getGroup(parts[2]);
            return g == null ? notFound() : handleGroupPost(session, g, parts[3]);
        } else if (parts.length == 4 && parts[1].equals("players")) {
            return main.getPlayerHandler().getPlayers().contains(parts[2])
                    ? handlePlayerPost(session, parts[2], parts[3]) : notFound();
        }
        return notFound();
    }

    private Response createGroup(IHTTPSession session) {
        GroupHandler gh = main.getGroupHandler();
        String name = param(session, "new-group-name", "");
        String superName = param(session, "new-group-super", "");

        boolean created;
        if (superName.isEmpty()) {
            created = gh.addGroup(name);
        } else {
            created = gh.addGroup(name, gh.getGroup(superName));
        }
        if (!created) {
            return page(pages.createGroup());
        }
        Bukkit.getScheduler().runTask(main, () -> main.getConfigs().updateGroups());
        return page(pages.group(gh.getGroup(name)));
    }

    private Response handleGroupPost(IHTTPSession session, Group g, String action) {
        GroupHandler gh = main.getGroupHandler();
        PlayerHandler ph = main.getPlayerHandler();
        switch (action) {
            case "settings" -> saveGroupSettings(session, g);
            case "permissions" -> {
                String permissions = param(session, "group-permissions", null);
                if (permissions != null) {
                    gh.setPermissions(toList(permissions), g);
                }
            }
            case "negated-permissions" -> {
                String permissions = param(session, "group-negated-permissions", null);
                if (permissions != null) {
                    gh.setNegatedPermissions(toList(permissions), g);
                }
            }
            case "add-player" -> {
                String player = param(session, "player-name", "");
                if (ph.getPlayers().contains(player)) {
                    ph.addGroup(g, player);
                }
            }
            case "remove-player" -> {
                String player = param(session, "remove-player-name", "");
                if (ph.getPlayers().contains(player)) {
                    ph.removeGroup(g, player);
                }
            }
            case "delete" -> {
                gh.deleteGroup(g);
                Bukkit.getScheduler().runTask(main, () -> main.groupDeleted(g));
                return redirect("/groups");
            }
            default -> {
                return notFound();
            }
        }
        main.reloadPlayers();
        return page(pages.group(g));
    }

    /**
     * Saves the settings through the GroupHandler, so they are written to the group files as well
     */
    private void saveGroupSettings(IHTTPSession session, Group g) {
        GroupHandler gh = main.getGroupHandler();
        gh.setOp(g, isChecked(session, "group-op"));

        Group defaultGroup = gh.getDefault();
        if (isChecked(session, "group-default")) {
            gh.setDefault(g);
        } else if (defaultGroup != null && defaultGroup.getName().equals(g.getName())) {
            gh.removeDefault();
        }

        String prefix = singleLine(param(session, "group-prefix", ""));
        if (prefix.isBlank()) {
            gh.deletePrefix(g);
        } else {
            gh.setPrefix(g, prefix);
        }
        String suffix = singleLine(param(session, "group-suffix", ""));
        if (suffix.isBlank()) {
            gh.deleteSuffix(g);
        } else {
            gh.setSuffix(g, suffix);
        }

        String rank = param(session, "group-rank", "0");
        try {
            gh.setRank(g, Integer.parseInt(rank));
        } catch (NumberFormatException e) {
            main.getLogger().warning("Could not parse the rank for the group " + g.getName());
        }
    }

    private Response handlePlayerPost(IHTTPSession session, String player, String action) {
        PlayerHandler ph = main.getPlayerHandler();
        switch (action) {
            case "permissions" -> {
                String permissions = param(session, "player-permissions", null);
                if (permissions != null) {
                    ph.setPermissions(toList(permissions), player);
                }
            }
            case "negated-permissions" -> {
                String permissions = param(session, "player-negated-permissions", null);
                if (permissions != null) {
                    ph.setNegatedPermissions(toList(permissions), player);
                }
            }
            case "name-color" -> {
                ChatColor color = ChatColor.getByChar(param(session, "name-color", "r"));
                if (color != null) {
                    ph.setPlayerNameColor(player, color);
                }
            }
            default -> {
                return notFound();
            }
        }
        main.reloadPlayers();
        return page(pages.player(player));
    }

    private Response login(IHTTPSession session) {
        try {
            session.parseBody(new HashMap<>());
        } catch (IOException | ResponseException e) {
            Response response = page(pages.login());
            response.closeConnection(true);
            return response;
        }
        boolean usernameOk = matches(main.getConfigFile().getUsername(), param(session, "username", ""));
        boolean passwordOk = matches(main.getConfigFile().getPassword(), param(session, "password", ""));
        if (!usernameOk || !passwordOk) {
            return page(pages.login());
        }
        Response response = redirect("/");
        response.addHeader("Set-Cookie", SESSION_COOKIE + "=" + sessions.create()
                + "; Path=/; Max-Age=" + SessionStore.LIFETIME_SECONDS + "; HttpOnly; SameSite=Strict");
        return response;
    }

    /**
     * Compares two credentials in constant time. Empty credentials never match.
     */
    private static boolean matches(String expected, String actual) {
        return expected != null && !expected.isBlank() && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String normalize(String uri) {
        return uri.length() > 1 && uri.endsWith("/") ? uri.substring(0, uri.length() - 1) : uri;
    }

    private static String param(IHTTPSession session, String name, String fallback) {
        List<String> values = session.getParameters().get(name);
        return values == null || values.isEmpty() ? fallback : values.getFirst();
    }

    private static boolean isChecked(IHTTPSession session, String name) {
        return param(session, name, "off").equals("on");
    }

    /**
     * Removes line breaks, because the group files store one value per line
     */
    private static String singleLine(String value) {
        return value.replaceAll("\\R", "");
    }

    private static LinkedList<String> toList(String text) {
        LinkedList<String> lines = new LinkedList<>();
        text.lines().map(String::trim).filter(line -> !line.isEmpty()).forEach(lines::add);
        return lines;
    }

    private static Response page(String html) {
        return newFixedLengthResponse(Response.Status.OK, HTML, html);
    }

    private Response notFound() {
        return newFixedLengthResponse(Response.Status.NOT_FOUND, HTML, pages.notFound());
    }

    private static Response redirect(String target) {
        Response response = newFixedLengthResponse(Response.Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "");
        response.addHeader("Location", target);
        return response;
    }
}
