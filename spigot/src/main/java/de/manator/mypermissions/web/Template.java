package de.manator.mypermissions.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the HTML files in the folder web. A placeholder looks like {{name}}.
 */
final class Template {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-z-]+)}}");

    /**
     * The content of all files that were already used
     */
    private static final Map<String, String> FILES = new ConcurrentHashMap<>();

    private Template() {
    }

    /**
     * Fills a template. A forgotten or misspelled value is an error, so no page shows a placeholder.
     *
     * @param name   The file without its ending, for example "components/field"
     * @param values The values as name, value, name, value... Everything except {@link Html} is escaped.
     */
    static Html render(String name, Object... values) {
        Map<String, Html> byName = new HashMap<>();
        for (int i = 0; i < values.length; i += 2) {
            byName.put((String) values[i], values[i + 1] instanceof Html html ? html : Html.text(values[i + 1]));
        }

        Set<String> unused = new HashSet<>(byName.keySet());
        String html = PLACEHOLDER.matcher(FILES.computeIfAbsent(name, Template::read)).replaceAll(match -> {
            Html value = byName.get(match.group(1));
            if (value == null) {
                throw new IllegalArgumentException("No value for " + match.group(1) + " in " + name);
            }
            unused.remove(match.group(1));
            return Matcher.quoteReplacement(value.markup());
        });
        if (!unused.isEmpty()) {
            throw new IllegalArgumentException("Unknown placeholders for " + name + ": " + unused);
        }
        return new Html(html);
    }

    private static String read(String name) {
        try (InputStream in = Template.class.getResourceAsStream("/web/" + name + ".html")) {
            if (in == null) {
                throw new IllegalArgumentException("The template " + name + " does not exist");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
