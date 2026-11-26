package de.persosim.rcp;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;

import org.eclipse.core.runtime.FileLocator;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

import de.persosim.rcp.utils.PlatformLogBridge;
import de.persosim.simulator.CommandParser;
import de.persosim.simulator.PersoSim;
import de.persosim.simulator.log.LinkedListLogListener;
import de.persosim.simulator.log.ConsoleErrorLogger;
import de.persosim.simulator.log.StartupProblemCollector;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.preferences.EclipsePreferenceAccessor;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;

public class Activator implements BundleActivator
{
	/**
	 * The log window's cache. It is not created here: the bundles that start before this one install it
	 * (see {@link LinkedListLogListener#installShared()}), so their messages are in it as well.
	 */
	private static LinkedListLogListener linkedListLogger = LinkedListLogListener.getShared();

	/** The profile the application starts with. Its file name comes from the one table that has it. */
	public static final String DEFAULT_PERSO_FILE = ProfileId.NPA_01.fileName();

	@Override
	public void start(BundleContext context) throws Exception
	{
		// First of all, so a failure during startup reaches the console: BasicLogger only falls back to it
		// while no listener is registered, and the log window's listener (registered below) counts as one
		// although the window itself is not open at startup.
		ConsoleErrorLogger.install();
		// Collects every WARN/ERROR/FATAL of the startup phase, so WizardPart can report them in one dialog.
		StartupProblemCollector.install();
		BasicLogger.log("START Activator RCP", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new EclipsePreferenceAccessor());
		PersoSimPreferenceManager.storePreference("PREF_NON_INTERACTIVE", Boolean.FALSE.toString(), false); // Reset to default gui-based mode
		setLinkedListLogger(LinkedListLogListener.installShared()); // already registered when a bundle started earlier
		// Right after the log window's cache exists: from here on Eclipse's own platform log (the !ENTRY blocks
		// of the .log file, which a -consoleLog launch echoes to the console) is in the PersoSim log as well,
		// so a problem reported by a foreign bundle is where the user looks for it.
		PlatformLogBridge.install();
		LogHelper.logEnvironmentInfo();
		ProfileHelper.checkHiddenProfilesSetting();
		de.persosim.simulator.ui.Activator.getDefault().setListLogListener(linkedListLogger);
		de.persosim.simulator.Activator.getDefault().enableService();
		startSimAndConnectToNativeDriver();
		de.persosim.simulator.soap.Activator.getDefault(); // call it just for bundle activation
		BasicLogger.log("END Activator RCP", LogLevel.TRACE, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	@Override
	public void stop(BundleContext context) throws Exception
	{
		de.persosim.simulator.Activator.getDefault().disableService();
	}

	private static void setLinkedListLogger(LinkedListLogListener logger)
	{
		linkedListLogger = logger;
	}

	/**
	 * This method handles the connection to the simulator. Its primary task is
	 * to ensure the simulator is up and running when a connection is
	 * initialized. This method uses the {@link Simulator} provided by the
	 * {@link de.persosim.simulator.Activator}.
	 */
	private void startSimAndConnectToNativeDriver()
	{
		de.persosim.simulator.Activator persoSimActivator = de.persosim.simulator.Activator.getDefault();
		PersoSim sim = persoSimActivator.getSim();
		try {
			sim.loadPersonalization(getDefaultPersonalization());
			sim.logStartOK();
		}
		catch (IOException e) {
			BasicLogger.logException(Activator.class, e, LogLevel.ERROR);
			ThemedMessageDialog.openError(null, "Error", "Failed to automatically load default personalization");
		}
	}

	/**
	 * This method returns a personalization which can be used as default.
	 *
	 * @return a default personalization
	 * @throws IOException
	 *             in error case
	 */
	private Personalization getDefaultPersonalization() throws IOException
	{
		Bundle pluginSimulator = de.persosim.simulator.Activator.getContext().getBundle();
		URL url = pluginSimulator.getEntry("personalization/" + ProfileHelper.PERSO_FILES_PARENT_DIR);
		URL resolvedUrl = FileLocator.resolve(url);
		File folder = new File(resolvedUrl.getFile());
		String pathString = folder.getAbsolutePath();

		ProfileHelper.setRootPathPersoFiles(Path.of(pathString));

		ProfileHelper.createAllMissingOverlayProfileFiles(ProfileHelper.getRootPathPersoFiles());

		pathString = pathString + File.separator + DEFAULT_PERSO_FILE;
		BasicLogger.log("Loading default personalization from '" + pathString + "'.", LogLevel.INFO, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));

		return CommandParser.getPerso(pathString, true);
	}

}
