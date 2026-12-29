package de.manator.mypermissions.web;

import org.bukkit.ChatColor;

/**
 * The name of a player with everything that the plugin adds in the game
 */
record NameTag(String prefix, String player, ChatColor color, String suffix, boolean prefixSpace, boolean suffixSpace) {
}
