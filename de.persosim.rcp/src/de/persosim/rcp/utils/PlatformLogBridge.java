package de.persosim.rcp.utils;

import org.eclipse.core.runtime.ILogListener;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.log.PersoSimLogTags;

/**
 * Feeds Eclipse's own platform log into the PersoSim log.
 * <p>
 * A bundle that reports a problem through {@code ILog} or the {@code StatusManager} writes into the platform
 * log: the {@code !ENTRY … !MESSAGE} blocks of the {@code .log} file, which a launch started with
 * {@code -consoleLog} also echoes to the console. These entries do not reach the application's own log
 * window by themselves, so a problem from a foreign bundle would be visible in the console (if at all) but
 * not where the user looks for it. This listener forwards every such entry to {@link BasicLogger}, i.e. to
 * the log window. It is installed as early as the RCP's activator, so entries from the startup are included.
 * <p>
 * The other direction cannot loop: {@code BasicLogger} writes to its own listeners only, never to the
 * platform log.
 */
public final class PlatformLogBridge {

	/**
	 * How many causes deep the search for the launcher's frame goes. A {@code getCause()} that hands back its
	 * own exception would otherwise never end, and no real report nests this far.
	 */
	private static final int MAX_CAUSE_DEPTH = 10;

	/** The launcher class that shows and removes the splash screen. */
	private static final String LAUNCHER_SPLASH_CLASS = "org.eclipse.equinox.launcher.JNIBridge";

	/** The listener, kept so it can be removed again; {@code null} while it is not installed. */
	private static ILogListener listener;

	private PlatformLogBridge() {
		// utility class
	}

	/** Starts forwarding the platform log to the PersoSim log. Installing twice does nothing. */
	public static synchronized void install() {
		if (listener != null) {
			return;
		}
		listener = (status, plugin) -> forward(status, plugin, 0);
		Platform.addLogListener(listener);
	}

	/** Stops forwarding. */
	public static synchronized void uninstall() {
		if (listener != null) {
			Platform.removeLogListener(listener);
			listener = null;
		}
	}

	/**
	 * Writes one platform-log entry to {@link BasicLogger}, its children after it.
	 *
	 * @param status the entry
	 * @param plugin the bundle that logged it
	 * @param depth  how deep in a multi-status this entry sits, so the nesting stays readable
	 */
	private static void forward(IStatus status, String plugin, int depth) {
		if (status == null || depth > 3) {
			// A multi-status can nest arbitrarily, but three levels are more than any real message needs.
			return;
		}
		String origin = plugin != null ? plugin : status.getPlugin();
		String message = "  ".repeat(depth) + (origin != null ? "[" + origin + "] " : "") + status.getMessage();
		LogTag tag = new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID);
		Throwable exception = status.getException();
		if (isSplashTeardown(exception)) {
			// Not an application problem, so it is not reported as one, and its children belong to it.
			BasicLogger.logException(message + " (the launcher removing its splash screen, without effect on"
					+ " the application)", exception, LogLevel.DEBUG, tag);
			return;
		}
		if (exception != null) {
			BasicLogger.logException(message, exception, levelOf(status), tag);
		} else {
			BasicLogger.log(message, levelOf(status), tag);
		}
		for (IStatus child : status.getChildren()) {
			forward(child, origin, depth + 1);
		}
	}

	/**
	 * Whether an exception reports that the launcher failed to remove its splash screen.
	 * <p>
	 * On GTK its native code looks for the SWT class {@code AccessibleObject} in the application class
	 * loader, where the classes of an OSGi bundle are not visible, and the platform logs the resulting
	 * {@code NoClassDefFoundError} as an error of {@code org.eclipse.equinox.app}. It happens once the window
	 * is up, the splash is gone either way and nothing of the application depends on it, so the entry is
	 * kept (at {@link LogLevel#DEBUG}, with its stack) but not counted among the startup's problems. Only the
	 * removal is treated this way. Everything else the launcher or any other bundle reports stays an error.
	 *
	 * @param exception the exception of a platform-log entry, may be {@code null}
	 * @return {@code true} for the failed removal of the splash screen
	 */
	static boolean isSplashTeardown(Throwable exception) {
		Throwable cause = exception;
		for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++, cause = cause.getCause()) {
			for (StackTraceElement frame : cause.getStackTrace()) {
				if (LAUNCHER_SPLASH_CLASS.equals(frame.getClassName())
						&& frame.getMethodName().toLowerCase().contains("takedown")) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * @param status a platform-log entry
	 * @return the matching PersoSim log level. An unknown severity counts as information
	 */
	private static LogLevel levelOf(IStatus status) {
		return switch (status.getSeverity()) {
		case IStatus.ERROR -> LogLevel.ERROR;
		case IStatus.WARNING -> LogLevel.WARN;
		case IStatus.CANCEL -> LogLevel.WARN;
		default -> LogLevel.INFO;
		};
	}
}
