package de.manator.mypermissions.fabric;

import de.manator.mypermissions.text.ChatColor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Turns texts with color codes into those of Minecraft
 * @author ManatorDE
 */
final class Texts {

	/** The length of a color in hexadecimal digits: x and six digits, each with the character in front */
	private static final int HEX_LENGTH = 14;

	private Texts() {
	}

	/**
	 * Converts a text
	 * @param text The text with color codes
	 * @return The text for Minecraft
	 */
	static Component parse(String text) {
		MutableComponent result = Component.empty();
		Style style = Style.EMPTY;
		int start = 0;
		int i = 0;
		while (i < text.length() - 1) {
			Integer hex = readHex(text, i);
			ChatFormatting format = text.charAt(i) == ChatColor.COLOR_CHAR ? ChatFormatting.getByCode(text.charAt(i + 1)) : null;
			if (hex == null && format == null) {
				i++;
				continue;
			}
			append(result, text.substring(start, i), style);
			style = hex != null ? Style.EMPTY.withColor(hex.intValue()) : style.applyLegacyFormat(format);
			i += hex != null ? HEX_LENGTH : 2;
			start = i;
		}
		append(result, text.substring(start), style);
		return result;
	}

	private static void append(MutableComponent result, String text, Style style) {
		if (!text.isEmpty()) {
			result.append(Component.literal(text).setStyle(style));
		}
	}

	/** Reads a color like \u00a7x\u00a7f\u00a7f\u00a70\u00a70\u00a7a\u00a7a */
	private static Integer readHex(String text, int start) {
		if (text.length() < start + HEX_LENGTH || text.charAt(start) != ChatColor.COLOR_CHAR
				|| Character.toLowerCase(text.charAt(start + 1)) != 'x') {
			return null;
		}
		int color = 0;
		for (int i = start + 2; i < start + HEX_LENGTH; i += 2) {
			int digit = Character.digit(text.charAt(i + 1), 16);
			if (text.charAt(i) != ChatColor.COLOR_CHAR || digit < 0) {
				return null;
			}
			color = color * 16 + digit;
		}
		return color;
	}
}
