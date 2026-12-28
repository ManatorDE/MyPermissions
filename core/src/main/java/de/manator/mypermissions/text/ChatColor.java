package de.manator.mypermissions.text;

import java.util.regex.Pattern;

/**
 * The colors and formats of Minecraft texts. The names are the same as in the class of Bukkit, because
 * they are saved in the files of the players.
 * @author ManatorDE
 */
public enum ChatColor {

	BLACK('0'),
	DARK_BLUE('1'),
	DARK_GREEN('2'),
	DARK_AQUA('3'),
	DARK_RED('4'),
	DARK_PURPLE('5'),
	GOLD('6'),
	GRAY('7'),
	DARK_GRAY('8'),
	BLUE('9'),
	GREEN('a'),
	AQUA('b'),
	RED('c'),
	LIGHT_PURPLE('d'),
	YELLOW('e'),
	WHITE('f'),
	MAGIC('k'),
	BOLD('l'),
	STRIKETHROUGH('m'),
	UNDERLINE('n'),
	ITALIC('o'),
	RESET('r');

	/**
	 * The character in front of every color code
	 */
	public static final char COLOR_CHAR = '\u00a7';

	/**
	 * All codes. x is the start of a color in hexadecimal digits.
	 */
	private static final String CODES = "0123456789abcdefklmnorxABCDEFKLMNORX";

	private static final Pattern COLOR_CODE = Pattern.compile(COLOR_CHAR + "[" + CODES + "]");

	private final char code;

	ChatColor(char code) {
		this.code = code;
	}

	/**
	 * Gets the letter or digit of the color code
	 * @return The character, for example 'c' for red
	 */
	public char getChar() {
		return code;
	}

	/**
	 * Checks if this changes the style of a text instead of its color
	 * @return True for example for bold
	 */
	public boolean isFormat() {
		return compareTo(MAGIC) >= 0 && this != RESET;
	}

	/**
	 * Checks if this is a color
	 * @return False for formats and RESET
	 */
	public boolean isColor() {
		return compareTo(MAGIC) < 0;
	}

	/**
	 * Finds a color by the letter or digit of its color code
	 * @param code The character in lower case
	 * @return The color or null if there is none
	 */
	public static ChatColor getByChar(char code) {
		for (ChatColor color : values()) {
			if (color.code == code) {
				return color;
			}
		}
		return null;
	}

	/**
	 * Finds a color by the letter or digit of its color code
	 * @param code A text that starts with the character in lower case
	 * @return The color or null if there is none
	 */
	public static ChatColor getByChar(String code) {
		return getByChar(code.charAt(0));
	}

	/**
	 * Turns color codes that somebody typed into real ones
	 * @param character The character that was typed in front of the codes, usually &amp;
	 * @param text The text
	 * @return The text with colors
	 */
	public static String translateAlternateColorCodes(char character, String text) {
		StringBuilder colored = new StringBuilder(text);
		for (int i = 0; i < colored.length() - 1; i++) {
			if (colored.charAt(i) == character && CODES.indexOf(colored.charAt(i + 1)) >= 0) {
				colored.setCharAt(i, COLOR_CHAR);
				colored.setCharAt(i + 1, Character.toLowerCase(colored.charAt(i + 1)));
			}
		}
		return colored.toString();
	}

	/**
	 * Removes all color codes
	 * @param text The text or null
	 * @return The text without colors
	 */
	public static String stripColor(String text) {
		return text == null ? null : COLOR_CODE.matcher(text).replaceAll("");
	}

	/**
	 * Gets the whole color code, so that colors can be put between texts with +
	 */
	@Override
	public String toString() {
		return String.valueOf(COLOR_CHAR) + code;
	}
}
