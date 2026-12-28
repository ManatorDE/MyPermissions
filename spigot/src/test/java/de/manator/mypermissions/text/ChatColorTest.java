package de.manator.mypermissions.text;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The colors of the core have to be the same as those of the server
 */
class ChatColorTest {

	@Test
	void hasTheSameColorsInTheSameOrder() {
		assertEquals(Arrays.stream(org.bukkit.ChatColor.values()).map(Enum::name).toList(),
				Arrays.stream(ChatColor.values()).map(Enum::name).toList());
	}

	@ParameterizedTest
	@EnumSource
	void isTheSameAsInBukkit(ChatColor color) {
		org.bukkit.ChatColor expected = org.bukkit.ChatColor.valueOf(color.name());
		assertEquals(expected.toString(), color.toString());
		assertEquals(expected.getChar(), color.getChar());
		assertEquals(expected.isColor(), color.isColor());
		assertEquals(expected.isFormat(), color.isFormat());
		assertEquals(color, ChatColor.getByChar(color.getChar()));
		assertEquals(color, ChatColor.getByChar(String.valueOf(color.getChar())));
	}

	@Test
	void knowsNoOtherCodes() {
		assertNull(ChatColor.getByChar('g'));
		assertNull(ChatColor.getByChar('A'));
		assertNull(org.bukkit.ChatColor.getByChar('A'));
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "&", "&&", "&c", "&C[Admin]&r", "&&c", "&g no &z color", "a & b", "&x&F&f&0&0&0&0hex", "&K&l&M&n&O",
			"\u00a7", "\u00a7cRed", "\u00a7\u00a7cc", "\u00a7X\u00a7gkept", "end&" })
	void changesTextsLikeBukkit(String text) {
		assertEquals(org.bukkit.ChatColor.translateAlternateColorCodes('&', text), ChatColor.translateAlternateColorCodes('&', text));
		assertEquals(org.bukkit.ChatColor.stripColor(text), ChatColor.stripColor(text));
	}

	@Test
	void acceptsNoText() {
		assertNull(ChatColor.stripColor(null));
	}
}
