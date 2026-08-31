package de.persosim.rcp.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Which entries of Eclipse's platform log are problems of the application, and which one is not.
 * <p>
 * Needs no display: the decision is made on an exception's stack alone.
 */
public class PlatformLogBridgeTest {

	private static final String LAUNCHER = "org.eclipse.equinox.launcher.JNIBridge";

	/** The entry a launch on GTK really produces, once the window is up. */
	@Test
	public void testTheLaunchersFailedSplashRemovalIsRecognised() {
		Throwable reported = new NoClassDefFoundError("org/eclipse/swt/accessibility/AccessibleObject");
		reported.setStackTrace(new StackTraceElement[] {
				new StackTraceElement(LAUNCHER, "_takedown_splash", null, -2),
				new StackTraceElement(LAUNCHER, "takeDownSplash", "JNIBridge.java", 137),
				new StackTraceElement("org.eclipse.equinox.launcher.Main", "takeDownSplash", "Main.java",
						2194) });

		assertTrue(PlatformLogBridge.isSplashTeardown(reported));
	}

	/** The platform wraps what it caught, so the frame can sit in a cause. */
	@Test
	public void testItIsAlsoRecognisedInACause() {
		Throwable cause = new NoClassDefFoundError("org/eclipse/swt/accessibility/AccessibleObject");
		cause.setStackTrace(
				new StackTraceElement[] { new StackTraceElement(LAUNCHER, "takeDownSplash", null, 137) });
		Throwable reported = new RuntimeException("Problems occurred when invoking code from plug-in", cause);
		reported.setStackTrace(new StackTraceElement[] {
				new StackTraceElement("org.eclipse.core.runtime.SafeRunner", "run", "SafeRunner.java", 47) });

		assertTrue(PlatformLogBridge.isSplashTeardown(reported));
	}

	/** A problem of the application keeps being one, whatever bundle reports it. */
	@Test
	public void testAnOrdinaryProblemIsNotTheSplashRemoval() {
		Throwable reported = new IllegalStateException("Socket for SOAP is already in use");
		reported.setStackTrace(new StackTraceElement[] { new StackTraceElement(
				"org.globaltester.control.soap.SoapControlEndpointManager", "publish", null, 120) });

		assertFalse(PlatformLogBridge.isSplashTeardown(reported));
	}

	/** Only the removal is harmless: a splash that cannot be *shown* is a real failure of the startup. */
	@Test
	public void testAFailureWhileShowingTheSplashIsNotExcused() {
		Throwable reported = new NoClassDefFoundError("org/eclipse/swt/accessibility/AccessibleObject");
		reported.setStackTrace(
				new StackTraceElement[] { new StackTraceElement(LAUNCHER, "showSplash", null, 120) });

		assertFalse(PlatformLogBridge.isSplashTeardown(reported));
	}

	/** Most entries carry no exception at all. */
	@Test
	public void testAnEntryWithoutAnExceptionIsNotTheSplashRemoval() {
		assertFalse(PlatformLogBridge.isSplashTeardown(null));
	}

	/** An exception that hands back itself as its cause must not keep the search going. */
	@Test
	public void testAnExceptionThatCausesItselfTerminates() {
		Throwable itsOwnCause = new RuntimeException("endless") {
			private static final long serialVersionUID = 1L;

			@Override
			public synchronized Throwable getCause() {
				return this;
			}
		};
		itsOwnCause.setStackTrace(new StackTraceElement[0]);

		assertFalse(PlatformLogBridge.isSplashTeardown(itsOwnCause));
	}
}
