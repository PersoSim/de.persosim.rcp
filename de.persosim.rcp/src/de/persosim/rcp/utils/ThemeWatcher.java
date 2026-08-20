package de.persosim.rcp.utils;

import java.util.function.BooleanSupplier;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

/**
 * Watches the system's colour scheme while the application runs and reports a change once.
 * <p>
 * SWT sends {@link SWT#Settings} when the operating system's settings change, including a scheme switch,
 * but not every platform does so reliably, so the watcher additionally polls every
 * {@value #POLL_INTERVAL_MS} ms. Both paths end in {@link #check()}, which fires the callback only when the
 * answer differs from the last one, so the expensive part (restyling the widget tree) happens once per
 * change and not on every settings event.
 */
public final class ThemeWatcher {

	/** How often the scheme is looked at, for platforms that do not send a settings event. */
	public static final int POLL_INTERVAL_MS = 2000;

	private final BooleanSupplier darkSupplier;
	private final Runnable onChange;
	private boolean dark;

	/**
	 * @param darkSupplier answers whether the system asks for a dark appearance
	 * @param onChange     run when the answer changed
	 */
	ThemeWatcher(BooleanSupplier darkSupplier, Runnable onChange) {
		this.darkSupplier = darkSupplier;
		this.onChange = onChange;
		this.dark = darkSupplier.getAsBoolean();
	}

	/**
	 * Installs a watcher on the given display: a {@link SWT#Settings} listener plus a periodic look. Both stop
	 * with the display.
	 *
	 * @param display  the display to watch
	 * @param onChange run on the UI thread whenever the scheme changed
	 * @return the watcher, so a caller can trigger a check itself
	 */
	public static ThemeWatcher install(Display display, Runnable onChange) {
		ThemeWatcher watcher = new ThemeWatcher(UiTheme::isDark, onChange);
		display.addListener(SWT.Settings, event -> {
			try {
				watcher.check();
			}
			catch (RuntimeException e) {
				BasicLogger.logException("applying the changed colour scheme failed", e, LogLevel.WARN);
			}
		});
		poll(display, watcher);
		return watcher;
	}

	/** @return whether the last known state is "dark" */
	public boolean isDark() {
		return dark;
	}

	/** Looks at the scheme and runs the callback if it changed since the last look. */
	public void check() {
		boolean current = darkSupplier.getAsBoolean();
		if (current != dark) {
			dark = current;
			onChange.run();
		}
	}

	/**
	 * Always re-arms itself until the display is gone, even when the look or the callback failed.
	 * <p>
	 * If the re-arming came after {@link #check()}, a callback that throws would end the whole chain and
	 * the application would notice no further scheme change.
	 */
	private static void poll(Display display, ThemeWatcher watcher) {
		if (display == null || display.isDisposed()) {
			return;
		}
		display.timerExec(POLL_INTERVAL_MS, () -> {
			if (display.isDisposed()) {
				return;
			}
			try {
				watcher.check();
			}
			catch (RuntimeException e) {
				BasicLogger.logException("applying the changed colour scheme failed", e, LogLevel.WARN);
			}
			finally {
				poll(display, watcher);
			}
		});
	}
}
