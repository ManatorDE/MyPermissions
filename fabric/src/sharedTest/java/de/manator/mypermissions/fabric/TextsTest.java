package de.manator.mypermissions.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

class TextsTest {

	private static List<Component> parts(String text) {
		return Texts.parse(text).getSiblings();
	}

	private static Style style(ChatFormatting... formats) {
		Style style = Style.EMPTY;
		for (ChatFormatting format : formats) {
			style = style.applyLegacyFormat(format);
		}
		return style;
	}

	@Test
	void textWithoutColorsStaysTheSame() {
		assertEquals(List.of(Component.literal("Hello & you")), parts("Hello & you"));
		assertTrue(parts("").isEmpty());
	}

	@Test
	void colorsEndFormats() {
		assertEquals(List.of(Component.literal("a"), Component.literal("b").setStyle(style(ChatFormatting.RED)),
				Component.literal("c").setStyle(style(ChatFormatting.RED, ChatFormatting.BOLD)),
				Component.literal("d").setStyle(style(ChatFormatting.GREEN)), Component.literal("e")),
				parts("a\u00a7cb\u00a7lc\u00a7ad\u00a7re"));
	}

	@Test
	void hexadecimalColorsWork() {
		List<Component> parts = parts("\u00a7x\u00a7f\u00a7f\u00a70\u00a78\u00a7A\u00a7aText");

		assertEquals("Text", parts.getFirst().getString());
		assertEquals(TextColor.fromRgb(0xff08aa), parts.getFirst().getStyle().getColor());
	}

	@Test
	void incompleteCodesAreShown() {
		assertEquals("\u00a7x\u00a7zText\u00a7", Texts.parse("\u00a7x\u00a7zText\u00a7").getString());
	}
}
