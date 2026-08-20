package de.persosim.rcp.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Test;

/**
 * Tests which stylesheet a colour scheme selects. The scheme itself comes from the operating system
 * ({@code Display.isSystemDarkTheme()}) and cannot be set from a test, so the mapping is checked with the
 * flag, which is the part the application decides.
 */
public class UiThemeTest {

	/** Each scheme has its own sheet, and both are shipped. */
	@Test
	public void testEachSchemeHasItsShippedStylesheet() {
		assertEquals(UiTheme.STYLESHEET_LIGHT, UiTheme.stylesheet(false));
		assertEquals(UiTheme.STYLESHEET_DARK, UiTheme.stylesheet(true));
		assertNotEquals("both schemes would use the same sheet", UiTheme.stylesheet(false),
				UiTheme.stylesheet(true));

		assertTrue(UiTheme.STYLESHEET_LIGHT + " is missing", Files.isRegularFile(bundleFile(UiTheme.STYLESHEET_LIGHT)));
		assertTrue(UiTheme.STYLESHEET_DARK + " is missing", Files.isRegularFile(bundleFile(UiTheme.STYLESHEET_DARK)));
	}

	/** The URI handed to the CSS engine points into this bundle. */
	@Test
	public void testTheCssUriPointsIntoTheBundle() {
		assertEquals("platform:/plugin/de.persosim.rcp/" + UiTheme.STYLESHEET_LIGHT, UiTheme.cssUri(false));
		assertEquals("platform:/plugin/de.persosim.rcp/" + UiTheme.STYLESHEET_DARK, UiTheme.cssUri(true));
	}

	/** Without a display the light scheme is chosen, and nothing may fail. */
	@Test
	public void testTheDefaultIsLight() {
		assertEquals(UiTheme.stylesheet(UiTheme.isDark()), UiTheme.stylesheet());
		assertEquals(UiTheme.cssUri(UiTheme.isDark()), UiTheme.cssUri());
	}

	/** Both sheets have to be packaged, otherwise the dark scheme would fall back to the built-in colours. */
	@Test
	public void testBothStylesheetsArePackaged() throws Exception {
		String buildProperties = Files.readString(bundleFile("build.properties"));

		assertTrue("css/default.css is not in bin.includes", buildProperties.contains(UiTheme.STYLESHEET_LIGHT));
		assertTrue("css/dark.css is not in bin.includes", buildProperties.contains(UiTheme.STYLESHEET_DARK));
	}

	/** @param relative a path inside the RCP bundle */
	private static Path bundleFile(String relative) {
		// The CWD of a test run is the test bundle, next to the RCP bundle.
		return Path.of("../de.persosim.rcp/" + relative);
	}
}
