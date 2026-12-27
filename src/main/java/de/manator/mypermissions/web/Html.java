package de.manator.mypermissions.web;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finished HTML. Templates escape every other value, so only this class can add markup to a page.
 */
record Html(String markup) {

    static final Html EMPTY = new Html("");

    /**
     * Escapes a text, so names, prefixes and permissions can't add own markup
     */
    static Html text(Object text) {
        return new Html(text.toString().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;"));
    }

    /**
     * Creates a component for every item and puts them in a row
     */
    static <T> Html each(Collection<T> items, Function<T, Html> component) {
        return new Html(items.stream().map(component).map(Html::markup).collect(Collectors.joining()));
    }

    static Html join(Html... parts) {
        return each(List.of(parts), Function.identity());
    }

    /**
     * An attribute without a value, for example "checked"
     */
    static Html flag(String name, boolean set) {
        return set ? new Html(" " + name) : EMPTY;
    }

    /**
     * Attributes with values. The names have to be constants, the values are escaped.
     */
    static Html attributes(Map<String, ?> attributes) {
        return each(attributes.entrySet(),
                entry -> new Html(" " + entry.getKey() + "=\"" + text(entry.getValue()).markup() + "\""));
    }
}
