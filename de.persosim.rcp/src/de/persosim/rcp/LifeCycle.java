package de.persosim.rcp;

import org.eclipse.e4.core.contexts.IEclipseContext;
import org.eclipse.e4.ui.internal.workbench.swt.IEventLoopAdvisor;
import org.eclipse.e4.ui.workbench.IWorkbench;
import org.eclipse.e4.ui.workbench.lifecycle.PostContextCreate;
import org.eclipse.swt.widgets.Display;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.rcp.utils.UiTheme;
import de.persosim.simulator.log.PersoSimLogTags;

/**
 * This implements logging of event loop exceptions as described
 * in https://stackoverflow.com/questions/48209573/custom-error-dialog-in-eclipse-e4-application
 * 
 * The use of the internal IEventLoopAdvisor seems to be the only valid solution at this time.
 */
public class LifeCycle {

	@SuppressWarnings("restriction")
	@PostContextCreate
	public void postContextCreate(IEclipseContext context) {
		applyColourScheme(context);
		context.set(IEventLoopAdvisor.class, new EventLoopAdvisor(context));
	}

	/**
	 * Hands the stylesheet of the system's colour scheme to the e4 CSS engine. This runs before the window is
	 * built, so overriding {@code cssURI} here replaces the sheet the product declares
	 * ({@code applicationCSS}), the light one, with the dark sheet while the system asks for a dark
	 * appearance. Everything coloured in code reads its colours from the same sheet ({@code ThemeColors}),
	 * so both stay in step.
	 *
	 * @param context the application context
	 */
	private static void applyColourScheme(IEclipseContext context) {
		boolean dark = UiTheme.isDark();
		// Hand the two stylesheets to the colour reader right here. It could look them up itself
		// (Platform.getBundle), but this bundle is the one that contains them, so the values are available
		// from the first widget on, and a failed lookup cannot leave the application on the built-in
		// colours (the cause of "the panels are not dark on the first start").
		UiTheme.provideStylesheets();
		context.set(IWorkbench.CSS_URI_ARG, UiTheme.cssUri(dark));
		// The title bar and the other pieces the operating system draws itself. This has to happen before
		// the first shell is created, which is why it sits here and not in the part.
		UiTheme.applyPlatformDarkMode(Display.getDefault(), dark);
		// From here on every dialog that becomes visible and every widget that is created is styled, whoever
		// builds it. Installed at the earliest point that has a display, because a dialog can appear before
		// the window exists: the SOAP endpoint's "port already in use" warning is queued with asyncExec from
		// an activator and would otherwise win the race against the part (see ThemeApplier).
		ThemeApplier.installDialogStyling(Display.getDefault());
		BasicLogger.log("Colour scheme of the system is " + (dark ? "dark" : "light") + ", using "
				+ UiTheme.stylesheet(dark), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	@SuppressWarnings("restriction")
	class EventLoopAdvisor implements IEventLoopAdvisor {
		EventLoopAdvisor(IEclipseContext appContext) {
			super();
		}

		@Override
		public void eventLoopIdle(final Display display) {
			display.sleep();
		}

		@Override
		public void eventLoopException(final Throwable exception) {
			BasicLogger.logException(getClass(), exception, LogLevel.ERROR);
		}
	}
}
