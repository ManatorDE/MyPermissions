package de.manator.mypermissions.web;

/**
 * A page without its frame
 *
 * @param title   The title of the browser tab
 * @param current The path of the marked item in the main menu, or null for a page without a menu
 * @param content Everything below the menu
 */
record Page(String title, String current, Html content) {
}
