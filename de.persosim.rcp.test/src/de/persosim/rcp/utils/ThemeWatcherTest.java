package de.persosim.rcp.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

/**
 * Tests the runtime detection of a colour-scheme change. The scheme itself comes from the operating system,
 * so the test feeds the watcher its own answer. A change must be reported exactly once, and an unchanged
 * setting must cost nothing (the reaction restyles the whole widget tree).
 */
public class ThemeWatcherTest {

	/** A change is reported once, not on every look. */
	@Test
	public void testAChangeIsReportedOnce() {
		AtomicBoolean dark = new AtomicBoolean(false);
		AtomicInteger changes = new AtomicInteger();
		ThemeWatcher watcher = new ThemeWatcher(dark::get, changes::incrementAndGet);

		dark.set(true);
		watcher.check();
		watcher.check();
		watcher.check();

		assertEquals("the change has to be reported exactly once", 1, changes.get());
		assertTrue("the watcher did not take over the new state", watcher.isDark());
	}

	/** Without a change nothing happens. The settings event fires for every system setting. */
	@Test
	public void testAnUnchangedSchemeDoesNothing() {
		AtomicBoolean dark = new AtomicBoolean(true);
		AtomicInteger changes = new AtomicInteger();
		ThemeWatcher watcher = new ThemeWatcher(dark::get, changes::incrementAndGet);

		watcher.check();
		watcher.check();

		assertEquals(0, changes.get());
		assertTrue(watcher.isDark());
	}

	/** Switching back is a change as well. */
	@Test
	public void testSwitchingBackAndForth() {
		AtomicBoolean dark = new AtomicBoolean(false);
		AtomicInteger changes = new AtomicInteger();
		ThemeWatcher watcher = new ThemeWatcher(dark::get, changes::incrementAndGet);

		dark.set(true);
		watcher.check();
		dark.set(false);
		watcher.check();

		assertEquals(2, changes.get());
		assertFalse(watcher.isDark());
	}

	/** The theme ids differ per scheme, so the engine really switches sheets. */
	@Test
	public void testTheThemeIdsBelongToTheSchemes() {
		assertEquals(UiTheme.THEME_ID_LIGHT, UiTheme.themeId(false));
		assertEquals(UiTheme.THEME_ID_DARK, UiTheme.themeId(true));
		// A null engine must not fail. The application then keeps the sheet it started with.
		UiTheme.register(null);
		UiTheme.apply(null, true);
	}
}
