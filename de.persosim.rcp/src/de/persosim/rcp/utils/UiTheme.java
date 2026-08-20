package de.persosim.rcp.utils;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.eclipse.e4.ui.css.swt.theme.IThemeEngine;
import java.lang.reflect.Method;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.simulator.log.PersoSimLogTags;

/**
 * Which of the two stylesheets the application uses: the operating system's colour scheme decides.
 * <p>
 * The application ships a light sheet ({@code css/default.css}) and a dark one ({@code css/dark.css}) with
 * the same selectors. {@link Display#isSystemDarkTheme()} reports the system setting (the dark
 * appearance on macOS, the dark GTK theme on Linux, "app mode: dark" on Windows), and
 * {@code de.persosim.rcp.LifeCycle} hands the matching sheet to the e4 CSS engine before the window is
 * built. Everything coloured in code and not by the engine (the header box, the flow bar, the log
 * dialog) reads its colours from the same sheets, see
 * {@link de.persosim.driver.connector.ui.theme.ThemeColors}.
 */
public final class UiTheme {

	/** The stylesheet used while the system is set to a light colour scheme. */
	/**
	 * Whether this is the Windows build. {@code SWT.getPlatform()} names the windowing system: "win32" on
	 * Windows, "gtk" on Linux, "cocoa" on macOS. The dark caption and the per-control platform theme below
	 * exist on Windows only.
	 */
	private static final boolean WIN32 = "win32".equals(SWT.getPlatform());
	/** Guards the "no dark caption" message, so it is logged once and not on every scheme change. */
	private static boolean captionUnavailableLogged;

	public static final String STYLESHEET_LIGHT = "css/default.css";
	/** The stylesheet used while the system is set to a dark colour scheme. */
	public static final String STYLESHEET_DARK = "css/dark.css";

	/** Theme ids the two sheets are registered under, so the engine can switch between them at runtime. */
	public static final String THEME_ID_LIGHT = "de.persosim.rcp.theme.light";
	public static final String THEME_ID_DARK = "de.persosim.rcp.theme.dark";

	private static final String PLATFORM_PREFIX = "platform:/plugin/de.persosim.rcp/";

	private UiTheme() {
		// utility class
	}

	/**
	 * @return whether the operating system asks for a dark appearance; {@code false} when that cannot be
	 *         determined (no display yet), which is the light default
	 */
	public static boolean isDark() {
		// One place decides, and it is the one the colours are read through: ThemeColors asks the platform
		// live where that is possible (GTK) and SWT otherwise.
		return ThemeColors.isDark();
	}

	/** @return the stylesheet of the current colour scheme, relative to the bundle root */
	public static String stylesheet() {
		return stylesheet(isDark());
	}

	/**
	 * @param dark whether the dark scheme is wanted
	 * @return the stylesheet of that scheme, relative to the bundle root
	 */
	public static String stylesheet(boolean dark) {
		return dark ? STYLESHEET_DARK : STYLESHEET_LIGHT;
	}

	/** @return the {@code platform:/plugin} URI the e4 CSS engine is given for the current scheme */
	public static String cssUri() {
		return cssUri(isDark());
	}

	/**
	 * @param dark whether the dark scheme is wanted
	 * @return the {@code platform:/plugin} URI of that scheme's stylesheet
	 */
	public static String cssUri(boolean dark) {
		return PLATFORM_PREFIX + stylesheet(dark);
	}

	/**
	 * Switches the platform's own dark rendering on or off for the parts SWT draws through the operating
	 * system and no stylesheet can reach: the **window's title bar**, the scrollbars, the combo and text
	 * decorations. These are display-data flags SWT/Win32 reads when a widget (and a shell) is created, so
	 * this has to run before the first window exists; {@code LifeCycle.postContextCreate} does that. On the
	 * other platforms the keys are unknown display data and are ignored (GTK and Cocoa follow the system
	 * theme by themselves).
	 *
	 * @param display the display to configure, or {@code null}
	 * @param dark    whether the system asks for a dark appearance
	 */
	public static void applyPlatformDarkMode(Display display, boolean dark) {
		if (display == null || display.isDisposed()) {
			return;
		}
		if (!WIN32) {
			// Everything below is Windows: the display flags are read by the win32 implementation only, and
			// the dark caption is a Windows attribute. GTK and Cocoa paint their decorations from the system
			// theme themselves. Returning early keeps the log clean, since this runs on every scheme change.
			return;
		}
		// The dark title bar (DwmSetWindowAttribute / AllowDarkModeForWindow behind the scenes).
		display.setData("org.eclipse.swt.internal.win32.useShellTitleColoring", Boolean.valueOf(dark));
		// Scrollbars and buttons in the Darkmode_Explorer theme, plus the dark combo and text icons.
		display.setData("org.eclipse.swt.internal.win32.useDarkModeExplorerTheme", Boolean.valueOf(dark));
		display.setData("org.eclipse.swt.internal.win32.Combo.useDarkTheme", Boolean.valueOf(dark));
		display.setData("org.eclipse.swt.internal.win32.Text.useDarkThemeIcons", Boolean.valueOf(dark));
		// Those flags are read when a shell is created (Shell.createHandle), so already open windows would
		// keep their caption until reopened. The same Windows attribute is therefore set on them directly,
		// so the title bar follows a change at runtime.
		for (Shell shell : display.getShells()) {
			applyDarkCaption(shell, dark);
		}
	}

	/**
	 * Sets (or clears) the dark caption of one window through {@code DwmSetWindowAttribute}, the call SWT makes
	 * itself when a shell is created. Reached by reflection because the class is the Win32-only
	 * {@code org.eclipse.swt.internal.win32.OS}, which is not on the classpath of a GTK or Cocoa build. There
	 * (and on an older Windows without the attribute) nothing happens. Both platforms follow the system
	 * theme by themselves.
	 *
	 * @param shell the window whose caption is meant
	 * @param dark  whether the caption is to be dark
	 */
	private static void applyDarkCaption(Shell shell, boolean dark) {
		if (shell == null || shell.isDisposed()) {
			return;
		}
		try {
			Class<?> os = Class.forName("org.eclipse.swt.internal.win32.OS");
			// DWMWA_USE_IMMERSIVE_DARK_MODE = 20 (19 on the first Windows 10 builds that had it)
			java.lang.reflect.Method dwmSetWindowAttribute = os.getMethod("DwmSetWindowAttribute", long.class,
					int.class, int[].class, int.class);
			long handle = shell.getClass().getField("handle").getLong(shell);
			int[] value = { dark ? 1 : 0 };
			for (int attribute : new int[] { 20, 19 }) {
				dwmSetWindowAttribute.invoke(null, handle, attribute, value, 4);
			}
			// Nudge the frame so the caption is repainted right away and not on the next activation.
			shell.setRedraw(false);
			shell.setRedraw(true);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// On Windows this should work. If it does not, the caption stays what the system paints. Said
			// once per session, not once per window and switch.
			if (!captionUnavailableLogged) {
				captionUnavailableLogged = true;
				// This is a Windows build (see WIN32), so the internals should be there: a failure here is a
				// real problem, not a platform difference. Hence ERROR, logged once per session.
				BasicLogger.log("Dark title bar not available: " + e, LogLevel.ERROR,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			}
		}
	}

	/**
	 * Re-themes the native controls of an already open window. Delegates to
	 * {@link ThemeApplier#applyPlatformTheme(Control, boolean)}. It is kept here because this bundle's
	 * scheme watcher calls it on every change.
	 *
	 * @param root the tree to re-theme, typically a shell
	 * @param dark whether the dark scheme is active
	 */
	public static void applyPlatformControlTheme(Control root, boolean dark) {
		ThemeApplier.applyPlatformTheme(root, dark);
	}


	/**
	 * Reads both stylesheets out of this bundle and hands them to
	 * {@link de.persosim.driver.connector.ui.theme.ThemeColors}, which then needs no bundle lookup of its own.
	 * Called once at startup, before the first widget exists.
	 */
	public static void provideStylesheets() {
		String light = read(STYLESHEET_LIGHT);
		String dark = read(STYLESHEET_DARK);
		if (light == null && dark == null) {
			BasicLogger.log("Neither stylesheet could be read from this bundle, so the built-in colours are used",
					LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
			return;
		}
		ThemeColors.useStylesheets(light, dark);
		BasicLogger.log("Stylesheets handed to the colour reader: " + STYLESHEET_LIGHT + " ("
				+ (light == null ? 0 : light.length()) + " chars), " + STYLESHEET_DARK + " ("
				+ (dark == null ? 0 : dark.length()) + " chars)", LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	/**
	 * @param path a path inside this bundle
	 * @return its content, or {@code null} if it cannot be read
	 */
	private static String read(String path) {
		Bundle bundle = FrameworkUtil.getBundle(UiTheme.class);
		URL url = bundle == null ? null : bundle.getEntry(path);
		if (url == null) {
			return null;
		}
		try (InputStream in = url.openStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			BasicLogger.logException("cannot read " + path, e, LogLevel.WARN);
			return null;
		}
	}

	/**
	 * @param dark whether the dark scheme is meant
	 * @return the theme id that scheme is registered under
	 */
	public static String themeId(boolean dark) {
		return dark ? THEME_ID_DARK : THEME_ID_LIGHT;
	}

	/**
	 * Registers both stylesheets with the CSS engine and activates the one the system asks for. Done in code
	 * and not through the {@code org.eclipse.e4.ui.css.swt.theme} extension point, so the engine can switch
	 * between them while the application runs.
	 *
	 * @param engine the theme engine, or {@code null} if there is none (then nothing happens)
	 */
	public static void register(IThemeEngine engine) {
		if (engine == null) {
			return;
		}
		engine.registerTheme(THEME_ID_LIGHT, "PersoSim Light", cssUri(false));
		engine.registerTheme(THEME_ID_DARK, "PersoSim Dark", cssUri(true));
	}

	/**
	 * Activates the theme of the given scheme. The engine restyles every widget it owns.
	 *
	 * @param engine the theme engine, or {@code null} if there is none (then nothing happens)
	 * @param dark   whether the dark scheme is wanted
	 */
	public static void apply(IThemeEngine engine, boolean dark) {
		if (engine == null) {
			return;
		}
		// false: do not persist the choice. The system setting decides, not a stored preference.
		engine.setTheme(themeId(dark), false);
		// The active theme is logged because the engine, not this code, styles the widgets it owns: if the
		// switch did not take, a widget is styled from the sheet the product declares (the light one), and a
		// window looks light on a dark system.
		String active = engine.getActiveTheme() == null ? "<none>" : engine.getActiveTheme().getId();
		BasicLogger.log("Applied the " + (dark ? "dark" : "light") + " colour scheme (" + stylesheet(dark)
				+ ", engine theme " + active + ")",
				LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}
}
