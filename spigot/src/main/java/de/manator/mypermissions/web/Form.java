package de.manator.mypermissions.web;

import java.util.LinkedList;
import java.util.List;
import java.util.Map;

/**
 * The values of a sent form
 */
record Form(Map<String, List<String>> values) {

    /**
     * Gets a value without line breaks, because the files of the plugin store one value per line
     *
     * @return The value or an empty text if it wasn't sent
     */
    String text(String name) {
        return raw(name).replaceAll("\\R", "");
    }

    boolean isChecked(String name) {
        return raw(name).equals("on");
    }

    /**
     * Gets a whole number
     *
     * @return The number or the fallback if it wasn't sent or isn't a number
     */
    int number(String name, int fallback) {
        try {
            return Integer.parseInt(text(name).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /**
     * Gets the lines of a text field without empty ones and duplicates
     */
    LinkedList<String> lines(String name) {
        return new LinkedList<>(raw(name).lines().map(String::trim).filter(line -> !line.isEmpty()).distinct().toList());
    }

    /**
     * Checks if the browser sent the field at all, so an incomplete request doesn't delete anything
     */
    boolean has(String name) {
        return values.containsKey(name);
    }

    private String raw(String name) {
        List<String> sent = values.get(name);
        return sent == null || sent.isEmpty() ? "" : sent.getFirst();
    }
}
