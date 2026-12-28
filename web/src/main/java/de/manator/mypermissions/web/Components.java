package de.manator.mypermissions.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;

import de.manator.mypermissions.text.ChatColor;

import com.google.gson.Gson;

/**
 * The parts that all pages are built of. Every method fills the template with the same purpose in web/components.
 */
final class Components {

    private Components() {
    }

    /**
     * Builds a path like /groups/Admin/settings
     */
    static String path(String... parts) {
        StringBuilder path = new StringBuilder();
        for (String part : parts) {
            path.append('/').append(URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return path.toString();
    }

    static Html heading(String title, Html... actions) {
        return Template.render("components/heading", "title", title, "actions", Html.join(actions));
    }

    static Html panel(String title, Html... content) {
        return Template.render("components/panel", "title", title, "content", Html.join(content));
    }

    static Html notice(Notice notice) {
        return Template.render("components/notice", "kind", notice.error() ? "error" : "success",
                "role", notice.error() ? "alert" : "status", "text", notice.text());
    }

    static Html buttonLink(String label, String href) {
        return Template.render("components/button-link", "label", label, "href", href);
    }

    // Forms

    static Html form(String action, String submit, Html... content) {
        return Template.render("components/form", "action", action, "submit", submit, "content", Html.join(content),
                "style", "primary", "confirm", Html.EMPTY);
    }

    /**
     * A form for something that can't be undone. The browser asks the question first.
     */
    static Html dangerForm(String action, String submit, String question) {
        return Template.render("components/form", "action", action, "submit", submit, "content", Html.EMPTY,
                "style", "danger", "confirm", Html.attributes(Map.of("data-confirm", question)));
    }

    static Html input(String id, String type, String label, String hint, Object value, Map<String, ?> attributes) {
        return field(id, label, hint, Template.render("components/input", "id", id, "type", type, "value", value,
                "attributes", Html.join(Html.attributes(attributes), describedBy(id, hint))));
    }

    static Html textarea(String id, String label, String hint, Collection<String> lines) {
        return field(id, label, hint, Template.render("components/textarea", "id", id, "value", String.join("\n", lines),
                "attributes", describedBy(id, hint)));
    }

    /**
     * A form for the permissions of a group or player
     *
     * @param hint        Explains which permissions are stronger
     * @param allowedEnds When allowed permissions end that are only given for some time
     * @param deniedEnds  The same for denied permissions
     */
    static Html permissionForm(String action, String hint, Collection<String> allowed, Collection<String> denied,
            Map<String, String> allowedEnds, Map<String, String> deniedEnds) {
        return form(action, "Save permissions", Template.render("components/permission-editor",
                "attributes", Html.attributes(Map.of("ends", new Gson().toJson(Map.of("allow", allowedEnds, "deny", deniedEnds)))),
                "allowed", textarea("allowed", "Allowed", "One permission per line", allowed),
                "denied", textarea("denied", "Denied", "One permission per line. Denied is stronger than allowed.", denied)),
                hidden("allowed-temporary", String.join("\n", allowedEnds.keySet())),
                hidden("denied-temporary", String.join("\n", deniedEnds.keySet())),
                hint("permissions", hint));
    }

    /**
     * A list to choose from
     *
     * @param value    Gets the value that is sent for an item
     * @param selected The value that is selected at first
     */
    static <T> Html select(String id, String label, String hint, Collection<T> items, Function<T, String> value,
            Function<T, String> name, String selected) {
        return select(id, label, hint, items, value, name, selected, Map.of());
    }

    static <T> Html select(String id, String label, String hint, Collection<T> items, Function<T, String> value,
            Function<T, String> name, String selected, Map<String, ?> attributes) {
        Html options = Html.each(items, item -> Template.render("components/option", "value", value.apply(item),
                "label", name.apply(item), "selected", Html.flag("selected", value.apply(item).equals(selected))));
        return field(id, label, hint, Template.render("components/select", "id", id, "options", options,
                "attributes", Html.join(Html.attributes(attributes), describedBy(id, hint))));
    }

    static Html check(String id, String label, String hint, boolean checked) {
        return Template.render("components/check", "id", id, "label", label, "hint", hint(id, hint),
                "attributes", Html.join(Html.flag("checked", checked), describedBy(id, hint)));
    }

    /**
     * A field for the time after which something ends
     */
    static Html duration(String id) {
        return input(id, "text", "For how long", "For example 12h, 30d or 1y. Leave it empty for no end.", "", Map.of("autocomplete", "off"));
    }

    private static Html hidden(String name, String value) {
        return Template.render("components/hidden", "name", name, "value", value);
    }

    private static Html field(String id, String label, String hint, Html control) {
        return Template.render("components/field", "id", id, "label", label, "control", control, "hint", hint(id, hint));
    }

    private static Html hint(String id, String text) {
        return text.isEmpty() ? Html.EMPTY : Template.render("components/hint", "id", id, "text", text);
    }

    private static Html describedBy(String id, String hint) {
        return hint.isEmpty() ? Html.EMPTY : Html.attributes(Map.of("aria-describedby", id + "-hint"));
    }

    // Lists

    /**
     * A list of links, or the text if there is nothing to show
     */
    static <T> Html rows(Collection<T> items, Function<T, Html> row, String emptyText) {
        return items.isEmpty() ? Template.render("components/empty", "text", emptyText)
                : Template.render("components/rows", "rows", Html.each(items, row));
    }

    static Html row(String href, Html lead, String name, Html... details) {
        return Template.render("components/row", "href", href, "lead", lead, "name", name, "details", Html.join(details));
    }

    /**
     * An entry of a list that can be removed from it
     *
     * @param note Is shown below the name, can be empty
     */
    static Html item(Html lead, String href, String name, String note, Html action) {
        return Template.render("components/item", "lead", lead, "href", href, "name", name, "note", note(note), "action", action);
    }

    /**
     * A small button in an entry of a list
     *
     * @param field The name under which the value is sent
     */
    static Html itemAction(String action, String field, String value, String label) {
        return Template.render("components/item-action", "action", action, "field", hidden(field, value),
                "value", value, "label", label);
    }

    /**
     * A short explanation
     */
    static Html note(String text) {
        return text.isEmpty() ? Html.EMPTY : Template.render("components/note", "text", text);
    }

    static Html more(String href, String text) {
        return Template.render("components/more", "href", href, "text", text);
    }

    /**
     * Links to the previous and next part of a long list
     *
     * @param href Gets the link to a part, the first one is 1
     */
    static Html pager(int page, int pages, IntFunction<String> href) {
        return pages <= 1 ? Html.EMPTY : Template.render("components/pager",
                "previous", page > 1 ? buttonLink("Previous", href.apply(page - 1)) : Html.EMPTY,
                "text", "Page " + page + " of " + pages,
                "next", page < pages ? buttonLink("Next", href.apply(page + 1)) : Html.EMPTY);
    }

    static Html filter(String label) {
        return Template.render("components/filter", "label", label);
    }

    static Html badge(String text) {
        return Template.render("components/badge", "text", text);
    }

    static Html rank(int rank) {
        return Template.render("components/rank", "rank", rank);
    }

    static Html avatar(String player) {
        return Template.render("components/avatar", "player", URLEncoder.encode(player, StandardCharsets.UTF_8));
    }

    /**
     * Shows a player like in the game
     */
    static Html nameTag(NameTag tag) {
        return Template.render("components/name-tag", "prefix", tag.prefix(), "player", tag.player(), "color", tag.color().getChar(),
                "suffix", tag.suffix(), "attributes", Html.join(Html.flag("prefix-space", tag.prefixSpace()), Html.flag("suffix-space", tag.suffixSpace())),
                "plain", ChatColor.stripColor(tag.prefix() + tag.player() + tag.suffix()));
    }
}
