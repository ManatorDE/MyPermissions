package de.manator.mypermissions.web;

import de.manator.mypermissions.Main;
import de.manator.mypermissions.groups.Group;

import fi.iki.elonen.NanoHTTPD;

import com.google.gson.Gson;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;

public class WebServerHTTPD extends NanoHTTPD {

    /**
     * After how many seconds the browser checks again if groups and players could be loaded
     */
    private static final int REFRESH_SECONDS = 5;

    private static final String SESSION_COOKIE = "mypermissions_session";

    private static final String HTML = "text/html; charset=utf-8";

    /**
     * How many bytes a form may have. Everything is written to the disk before it is read, so without
     * a limit anybody could fill it. A login is tiny, but the permissions of a group can be a long list.
     */
    private static final long MAX_LOGIN_SIZE = 10_000;
    private static final long MAX_FORM_SIZE = 5_000_000;

    /**
     * Every connection has its own thread. A browser uses at most six at the same time.
     */
    private static final int MAX_CONNECTIONS = 100;

    private final Main main;

    /**
     * Only own files may be loaded, except for the heads of the players. This way, markup that
     * somehow gets into a page can't run scripts.
     */
    private static final String CONTENT_SECURITY_POLICY = "default-src 'none'; script-src 'self'; style-src 'self'; "
            + "font-src 'self'; img-src 'self' https://cravatar.eu; connect-src 'self'; form-action 'self'; "
            + "base-uri 'none'; frame-ancestors 'none'";

    private final SessionStore sessions = new SessionStore(System::currentTimeMillis);

    private final LoginThrottle throttle = new LoginThrottle(System::currentTimeMillis);

    private final TrustedProxies proxies;

    private final Pages pages;

    private final Actions actions;

    public WebServerHTTPD(Main main, int port) {
        super(port);
        setAsyncRunner(new DefaultAsyncRunner() {
            @Override
            public void exec(ClientHandler client) {
                if (getRunning().size() < MAX_CONNECTIONS) {
                    super.exec(client);
                } else {
                    client.close();
                }
            }
        });
        this.main = main;
        this.proxies = new TrustedProxies(main.getConfigFile().getTrustedProxies(), main.getLogger());
        this.pages = new Pages(main);
        this.actions = new Actions(main);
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

        String id = session.getCookies().read(SESSION_COOKIE);
        boolean loggedIn = sessions.use(id);
        if (path.equals("/login")) {
            if (loggedIn) {
                return refuse("/");
            }
            return post ? login(session) : page(Response.Status.OK, pages.login(), null);
        }
        if (!loggedIn) {
            return refuse("/login");
        }
        if (post && path.equals("/logout")) {
            sessions.remove(id);
            return withSession(refuse("/login"), "", 0);
        }

        if (!main.isReady()) {
            return get ? notReady() : refuse("/");
        }

        if (get && path.equals("/api/permissions")) {
            return json(pages.suggestPermissions(new Form(session.getParameters()).text("q")));
        }
        if (get && path.equals("/api/players")) {
            return json(pages.suggestPlayers(new Form(session.getParameters()).text("q")));
        }

        // The cookie has to live as long as the session, which was just extended
        return withSession(post ? submit(session, path, id) : show(get ? path : "", new Form(session.getParameters()), id), id, SessionStore.LIFETIME_SECONDS);
    }

    /**
     * Sends the browser to another page instead of handling its request
     */
    private static Response refuse(String target) {
        Response response = redirect(target);
        // The body of the request is never read, so the connection can't be reused
        response.closeConnection(true);
        return response;
    }

    /**
     * Explains why there is nothing to see. The plugin keeps trying, so the browser loads the page again on its own.
     */
    private Response notReady() {
        Response response = page(Response.Status.SERVICE_UNAVAILABLE, pages.notReady(), null);
        response.addHeader("Refresh", String.valueOf(REFRESH_SECONDS));
        return response;
    }

    private Response show(String path, Form query, String sessionId) {
        Page page = findPage(path, query);
        Notice notice = sessions.takeNotice(sessionId);
        return page == null ? page(Response.Status.NOT_FOUND, pages.notFound(), notice) : page(Response.Status.OK, page, notice);
    }

    /**
     * Finds the page of a path
     *
     * @param query The part of the address after the ?
     * @return The page or null if it doesn't exist
     */
    private Page findPage(String path, Form query) {
        switch (path) {
            case "/" -> {
                return pages.overview();
            }
            case "/groups" -> {
                return pages.groupList();
            }
            case "/players" -> {
                return pages.playerList(query);
            }
            case "/manage" -> {
                return pages.settings();
            }
            case "/create-group" -> {
                return pages.createGroup();
            }
            default -> {
                // The page of a group or player
            }
        }
        String[] parts = path.split("/");
        if (parts.length != 3) {
            return null;
        }
        if (parts[1].equals("players")) {
            return main.getPlayerHandler().isKnown(parts[2]) ? pages.player(parts[2]) : null;
        }
        Group g = parts[1].equals("groups") ? main.getGroupHandler().getGroup(parts[2]) : null;
        return g == null ? null : pages.group(g);
    }

    /**
     * Handles a form. The browser then loads the next page on its own, so reloading it
     * doesn't send the form again.
     */
    private Response submit(IHTTPSession session, String path, String sessionId) {
        if (getLength(session) > MAX_FORM_SIZE) {
            return tooLarge();
        }
        Form form = readForm(session);
        if (form == null) {
            return badRequest();
        }
        Actions.Result result = actions.handle(path, form);
        if (result == null) {
            return page(Response.Status.NOT_FOUND, pages.notFound(), null);
        }
        sessions.setNotice(sessionId, result.notice());
        return redirect(result.target());
    }

    private Response login(IHTTPSession session) {
        if (getLength(session) > MAX_LOGIN_SIZE) {
            return tooLarge();
        }
        Form form = readForm(session);
        if (form == null) {
            return badRequest();
        }
        String address = proxies.findClient(session.getRemoteIpAddress(), session.getHeaders().get("x-forwarded-for"));
        if (!throttle.tryLogin(address)) {
            return page(Response.Status.TOO_MANY_REQUESTS, pages.login(), Notice.error("Too many attempts. Try again in a minute."));
        }
        boolean usernameOk = matches(main.getConfigFile().getUsername(), form.text("username"));
        boolean passwordOk = matches(main.getConfigFile().getPassword(), form.text("password"));
        if (!usernameOk || !passwordOk) {
            return page(Response.Status.OK, pages.login(), Notice.error("The user name or password is wrong."));
        }
        throttle.reset(address);
        return withSession(redirect("/"), sessions.create(), SessionStore.LIFETIME_SECONDS);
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

    /**
     * Reads a sent form
     *
     * @return The form or null if the request is broken
     */
    private Form readForm(IHTTPSession session) {
        try {
            session.parseBody(new HashMap<>());
            return new Form(session.getParameters());
        } catch (IOException | ResponseException e) {
            main.getLogger().warning("Could not read web request: " + e.getMessage());
            return null;
        }
    }

    /**
     * Gets the size of a form as the browser announced it. Not more than that is read.
     */
    private static long getLength(IHTTPSession session) {
        String length = session.getHeaders().get("content-length");
        try {
            return length == null ? 0 : Long.parseLong(length);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }

    private static Response badRequest() {
        return fail(Response.Status.BAD_REQUEST, "Bad request");
    }

    private static Response tooLarge() {
        return fail(Response.Status.PAYLOAD_TOO_LARGE, "The form is too large");
    }

    private static Response fail(Response.Status status, String text) {
        Response response = newFixedLengthResponse(status, MIME_PLAINTEXT, text);
        response.closeConnection(true);
        return response;
    }

    private static Response page(Response.Status status, Page page, Notice notice) {
        return newFixedLengthResponse(status, HTML, Pages.render(page, notice));
    }

    private static Response json(Object value) {
        return newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", new Gson().toJson(value));
    }

    private static Response redirect(String target) {
        Response response = newFixedLengthResponse(Response.Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "");
        response.addHeader("Location", target);
        return response;
    }

    private static Response withSession(Response response, String id, int seconds) {
        response.addHeader("Set-Cookie", SESSION_COOKIE + "=" + id + "; Path=/; Max-Age=" + seconds + "; HttpOnly; SameSite=Strict");
        return response;
    }
}
