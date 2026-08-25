package de.persosim.rcp.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.swt.graphics.RGB;
import org.junit.Test;

import de.persosim.driver.connector.ui.theme.ThemeColors;

/**
 * Tests that every colour of the interface comes from the stylesheets. The code that paints what the
 * CSS engine does not reach (the header box, the flow bar, the validation highlights, the log window, the
 * two dialogs) asks {@link ThemeColors}, and this test reads the **shipped** sheets: a renamed rule, a
 * notation the reader does not know or a value that does not match the built-in fallback fails here and
 * not as a wrong colour on screen.
 */
public class ThemeColorsTest {

	/** The shipped stylesheets. The CWD of a test run is the test bundle, next to the RCP bundle. */
	private static final Path LIGHT = Path.of("../de.persosim.rcp/" + UiTheme.STYLESHEET_LIGHT);
	private static final Path DARK = Path.of("../de.persosim.rcp/" + UiTheme.STYLESHEET_DARK);

	/** Every colour the code asks for is declared in both sheets and matches the built-in fallback. */
	@Test
	public void testEveryColourIsDeclaredInBothSheets() throws IOException {
		String light = Files.readString(LIGHT, StandardCharsets.UTF_8);
		String dark = Files.readString(DARK, StandardCharsets.UTF_8);

		for (ThemeColors.Key key : ThemeColors.Key.values()) {
			RGB fromLight = colour(light, key);
			RGB fromDark = colour(dark, key);
			assertNotNull(key + " is not declared in " + UiTheme.STYLESHEET_LIGHT, fromLight);
			assertNotNull(key + " is not declared in " + UiTheme.STYLESHEET_DARK, fromDark);
			assertEquals(key + ": the light sheet and the built-in fallback differ, update one of them",
					key.fallback(false), fromLight);
			assertEquals(key + ": the dark sheet and the built-in fallback differ, update one of them",
					key.fallback(true), fromDark);
		}
	}

	/** The surfaces and the text have to differ between the schemes, otherwise the dark sheet is pointless. */
	@Test
	public void testTheSchemesDifferWhereItMatters() throws IOException {
		String light = Files.readString(LIGHT, StandardCharsets.UTF_8);
		String dark = Files.readString(DARK, StandardCharsets.UTF_8);

		for (ThemeColors.Key key : new ThemeColors.Key[] { ThemeColors.Key.PANEL, ThemeColors.Key.TEXT,
				ThemeColors.Key.ACCENT, ThemeColors.Key.STATE_NORMAL, ThemeColors.Key.LOG_DEFAULT }) {
			assertNotEquals(key + " is the same in both schemes", colour(light, key), colour(dark, key));
		}
	}

	/**
	 * The panel colour is written once per rule, so nothing can drift apart inside a rule. It may appear in
	 * another key's rule: the header row and the footer flow bar have the same value today and stay
	 * separately configurable.
	 */
	@Test
	public void testThePanelColourIsDeclaredOnlyOnce() throws IOException {
		assertDeclaredOnce(LIGHT, ThemeColors.Key.PANEL.fallback(false));
		assertDeclaredOnce(DARK, ThemeColors.Key.PANEL.fallback(true));
	}

	/** Both notations the reader knows, plus what it must not accept. */
	@Test
	public void testNotations() {
		assertEquals(new RGB(248, 251, 246),
				ThemeColors.parse("Composite.rightPanel{background-color:#F8FBF6;}", "Composite.rightPanel",
						"background-color"));
		assertEquals(new RGB(1, 2, 3), ThemeColors.parse(
				"Composite.rightPanel {\n  background-color:  rgb( 1 , 2 , 3 ) ;\n}", "Composite.rightPanel",
				"background-color"));
		assertEquals("the selector may sit in a list, other declarations are skipped", new RGB(0xAA, 0xBB, 0xCC),
				ThemeColors.parse("Composite.leftPanel, Composite.rightPanel, Group {\n  color: #195bac;\n"
						+ "  background-color: #aabbcc;\n}", "Composite.rightPanel", "background-color"));
		assertNull("a comment must not be read", ThemeColors.parse(
				"/* Composite.rightPanel { background-color: #010203; } */", "Composite.rightPanel",
				"background-color"));
		assertNull("a colour name is not a notation the reader knows",
				ThemeColors.parse("Composite.rightPanel { background-color: white; }", "Composite.rightPanel",
						"background-color"));
		assertNull("\"color\" must not match \"background-color\"",
				ThemeColors.parse("Label.fieldValue { background-color: #010203; }", "Label.fieldValue", "color"));
		assertNull(ThemeColors.parse(null, "Composite.rightPanel", "background-color"));
	}

	private static RGB colour(String stylesheet, ThemeColors.Key key) {
		return ThemeColors.parse(stylesheet, key.selector(), key.property());
	}

	/**
	 * The panel colour must be written once per rule: the code reads it out of the panel rule, so it
	 * may not be repeated inside it. Another key's rule may have the same value (the header row and the
	 * footer flow bar do today, and they stay separately configurable), so this counts per rule, not per
	 * sheet.
	 *
	 * @param sheet  the stylesheet to read
	 * @param colour the colour that may appear once per rule
	 * @throws IOException if the sheet cannot be read
	 */
	private static void assertDeclaredOnce(Path sheet, RGB colour) throws IOException {
		String stylesheet = Files.readString(sheet, StandardCharsets.UTF_8);
		String hex = String.format("#%02x%02x%02x", colour.red, colour.green, colour.blue);

		for (String rule : stylesheet.split("\\}")) {
			int declarations = rule.split("background-color\\s*:\\s*" + hex, -1).length - 1;
			String selector = rule.substring(rule.lastIndexOf("*/") + 2).trim().split("\\{")[0].trim();
			assertTrue(sheet + ": rule \"" + selector + "\" declares " + hex + " " + declarations
					+ " times, once is the maximum", declarations <= 1);
		}
	}
}
