package de.persosim.rcp.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.swt.graphics.RGB;
import org.junit.Test;

/**
 * Tests that the panel colour has a single source: the stylesheet. The header box, the flow bar and the
 * log dialog are coloured in code (the CSS engine does not reach a JFace dialog), and that code reads the
 * value from {@code css/default.css}. This test reads the shipped stylesheet, so a value the reader cannot
 * parse or a renamed rule fails here and does not show up as two shades of green.
 */
public class CssPanelColorTest {

	/** The shipped stylesheet. The CWD of a test run is the test bundle, next to the RCP bundle. */
	private static final Path STYLESHEET = Path.of("../de.persosim.rcp/" + CssPanelColor.STYLESHEET);

	/** The colour the shipped stylesheet declares, and thus the colour the code paints. */
	@Test
	public void testTheShippedStylesheetIsReadable() throws IOException {
		RGB colour = CssPanelColor.parse(Files.readString(STYLESHEET, StandardCharsets.UTF_8));

		assertNotNull("the rule for " + CssPanelColor.SOURCE_SELECTOR + " gives no colour;"
				+ " has the selector or the notation changed?", colour);
		// The built-in value is only used when the stylesheet cannot be read at all. Keeping it equal means
		// that case looks the same as the normal one.
		assertEquals("the shade was changed in the stylesheet. Update CssPanelColor.FALLBACK to match,"
				+ " it is the value used when the stylesheet cannot be read", CssPanelColor.FALLBACK, colour);
	}

	/** The value is written only once in the stylesheet, so nothing can drift apart inside the CSS either. */
	@Test
	public void testTheColourIsDeclaredOnlyOnce() throws IOException {
		String stylesheet = Files.readString(STYLESHEET, StandardCharsets.UTF_8);
		String hex = String.format("#%02x%02x%02x", CssPanelColor.FALLBACK.red, CssPanelColor.FALLBACK.green,
				CssPanelColor.FALLBACK.blue);

		int declarations = stylesheet.split("background-color\\s*:\\s*" + hex, -1).length - 1;

		assertEquals("the panel colour is declared more than once: " + declarations + " times", 1, declarations);
	}

	/** Both notations the reader knows, whitespace and casing included. */
	@Test
	public void testHexAndRgbNotation() {
		assertEquals(new RGB(248, 251, 246),
				CssPanelColor.parse("Composite.rightPanel{background-color:#F8FBF6;}"));
		assertEquals(new RGB(1, 2, 3),
				CssPanelColor.parse("Composite.rightPanel {\n  background-color:  rgb( 1 , 2 , 3 ) ;\n}"));
	}

	/** The selector may sit in a list, and other declarations of the rule are skipped. */
	@Test
	public void testSelectorListAndOtherDeclarations() {
		String stylesheet = "Composite.leftPanel, Composite.rightPanel, Group {\n"
				+ "  color: #195bac;\n  background-color: #aabbcc;\n  font-size: 11px;\n}";

		assertEquals(new RGB(0xAA, 0xBB, 0xCC), CssPanelColor.parse(stylesheet));
	}

	/** A commented-out declaration must not be picked up, and an unknown notation gives no colour. */
	@Test
	public void testCommentsAndUnknownNotations() {
		assertNull("a comment was read", CssPanelColor.parse(
				"/* Composite.rightPanel { background-color: #010203; } */ Shell { background-color: white; }"));
		assertNull("a named colour is not a notation the reader knows",
				CssPanelColor.parse("Composite.rightPanel { background-color: white; }"));
		assertNull(CssPanelColor.parse("Composite.rightPanel { color: #010203; }"));
		assertNull(CssPanelColor.parse(null));
	}
}
