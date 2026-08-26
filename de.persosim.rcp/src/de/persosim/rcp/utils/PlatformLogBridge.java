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
		if (status.getException() != null) {
			BasicLogger.logException(message, status.getException(), levelOf(status), tag);
		} else {
			BasicLogger.log(message, levelOf(status), tag);
		}
		for (IStatus child : status.getChildren()) {
			forward(child, origin, depth + 1);
		}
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
