package de.manator.mypermissions.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class TemplateTest {

	@Test
	void valuesAreEscaped() {
		assertEquals("<span class=\"badge\">&lt;b&gt; &amp; &quot;&#39;</span>",
				Template.render("components/badge", "text", "<b> & \"'").markup());
	}

	@Test
	void componentsAreInsertedAsMarkup() {
		assertTrue(Template.render("components/rows", "rows", Components.badge("a")).markup().contains("<span class=\"badge\">a</span>"));
	}

	@Test
	void valuesCanContainPlaceholdersAndDollarSigns() {
		assertEquals("<span class=\"badge\">{{text}} $1 \\</span>", Template.render("components/badge", "text", "{{text}} $1 \\").markup());
	}

	@Test
	void mistakesInTheCodeAreErrors() {
		assertThrows(IllegalArgumentException.class, () -> Template.render("components/badge"));
		assertThrows(IllegalArgumentException.class, () -> Template.render("components/badge", "text", "a", "txet", "b"));
		assertThrows(IllegalArgumentException.class, () -> Template.render("components/missing"));
	}

	@Test
	void attributesAreEscaped() {
		assertEquals(" data-confirm=\"&quot; onclick=&quot;\"", Html.attributes(Map.of("data-confirm", "\" onclick=\"")).markup());
		assertEquals("", Html.flag("checked", false).markup());
	}

	@Test
	void pathsAreEncoded() {
		assertEquals("/groups/VIP%20%2B%3F%23", Components.path("groups", "VIP +?#"));
	}

	@Test
	void theSelectedOptionIsMarked() {
		String select = Components.select("a", "A", "", List.of("x", "y"), item -> item, item -> item, "y").markup();

		assertTrue(select.contains("<option value=\"x\">x</option>"));
		assertTrue(select.contains("<option value=\"y\" selected>y</option>"));
	}
}
