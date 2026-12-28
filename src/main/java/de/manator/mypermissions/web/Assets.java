package de.manator.mypermissions.web;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.CRC32;

import fi.iki.elonen.NanoHTTPD;
import fi.iki.elonen.NanoHTTPD.IHTTPSession;
import fi.iki.elonen.NanoHTTPD.Response;

/**
 * The styles, scripts, fonts and images of the web interface. They are public, because the login needs them.
 */
final class Assets {

    private static final String FOLDER = "/assets/";
    private static final String SCRIPT = "text/javascript; charset=utf-8";
    private static final String FONT = "font/woff2";

    /**
     * All files that can be requested, with their types. Everything else in the plugin stays private.
     */
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("logo.png", "image/png"),
            Map.entry("style.css", "text/css; charset=utf-8"),
            Map.entry("head.js", SCRIPT),
            Map.entry("app.js", SCRIPT),
            Map.entry("minecraft-text.js", SCRIPT),
            Map.entry("name-tag.js", SCRIPT),
            Map.entry("permission-editor.js", SCRIPT),
            Map.entry("color-picker.js", SCRIPT),
            Map.entry("suggest.js", SCRIPT),
            Map.entry("fonts/atkinson-next.woff2", FONT),
            Map.entry("fonts/atkinson-mono.woff2", FONT),
            Map.entry("fonts/monocraft.woff2", FONT),
            Map.entry("fonts/monocraft-extra.woff2", FONT));

    private static final Map<String, Asset> LOADED = new ConcurrentHashMap<>();

    private record Asset(byte[] content, String etag) {
    }

    private Assets() {
    }

    /**
     * Gets the response for a file
     *
     * @return The response or null if the path isn't a public file
     */
    static Response serve(IHTTPSession session, String path) {
        String name = path.startsWith(FOLDER) ? path.substring(FOLDER.length()) : "";
        String type = TYPES.get(name);
        if (type == null) {
            return null;
        }
        Asset asset = LOADED.computeIfAbsent(name, Assets::load);
        boolean known = asset.etag().equals(session.getHeaders().get("if-none-match"));
        byte[] content = known ? new byte[0] : asset.content();
        Response response = NanoHTTPD.newFixedLengthResponse(known ? Response.Status.NOT_MODIFIED : Response.Status.OK, type,
                new ByteArrayInputStream(content), content.length);
        response.addHeader("ETag", asset.etag());
        // The browser asks every time, so an update of the plugin shows up immediately
        response.addHeader("Cache-Control", "no-cache");
        return response;
    }

    private static Asset load(String name) {
        try (InputStream in = Assets.class.getResourceAsStream("/web" + FOLDER + name)) {
            byte[] content = in.readAllBytes();
            CRC32 checksum = new CRC32();
            checksum.update(content);
            return new Asset(content, "\"" + Long.toHexString(checksum.getValue()) + "\"");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
