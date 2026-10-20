package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.junit.After;
import org.junit.Test;

import de.persosim.simulator.log.StartupProblemCollector;

/**
 * Tests at what point the problems of the startup are reported.
 * <p>
 * Some problems arrive only after the window is up: the socket adapter runs into its occupied port while
 * the window is already being rendered, so a report taken at that moment would miss it. The report
 * therefore waits until nothing new has arrived for a while, and appears at the latest after a deadline.
 * Display-free: both are decisions, not widgets.
 */
public class StartupReportTimingTest {

	@After
	public void tearDown() {
		// Never leave a listener behind: BasicLogger is process-wide.
		StartupProblemCollector.uninstall();
	}

	/** While problems are still arriving the report waits. */
	@Test
	public void testTheReportWaitsWhileProblemsKeepArriving() {
		assertFalse("a problem 100 ms ago is no reason to report yet",
				WizardPart.startupReportIsDue(100, 400));
		assertFalse(WizardPart.startupReportIsDue(500, 2000));
	}

	/** Once the startup has gone quiet, the report is due. */
	@Test
	public void testAQuietStartupIsReported() {
		assertTrue(WizardPart.startupReportIsDue(1500, 2000));
	}

	/** A startup without a single problem does not wait at all, because there is nothing to show. */
	@Test
	public void testWithoutAProblemNothingIsWaitedFor() {
		assertTrue(WizardPart.startupReportIsDue(Long.MAX_VALUE, 0));
	}

	/** Whatever keeps coming, the report is shown at the latest after the deadline. */
	@Test
	public void testTheDeadlineEndsTheWaiting() {
		assertTrue("problems still arriving, but the deadline is reached",
				WizardPart.startupReportIsDue(0, 8000));
		assertTrue(WizardPart.startupReportIsDue(0, 20000));
	}

	/** The collector reports how long the startup has been quiet, and the rule takes this as input. */
	@Test
	public void testTheCollectorReportsHowLongItHasBeenQuiet() {
		assertEquals("no collector installed", Long.MAX_VALUE, StartupProblemCollector.millisSinceLastProblem());

		StartupProblemCollector.install();
		assertEquals("nothing logged yet", Long.MAX_VALUE, StartupProblemCollector.millisSinceLastProblem());

		BasicLogger.log("port 9876 is occupied", LogLevel.ERROR);
		assertTrue("a problem just arrived", StartupProblemCollector.millisSinceLastProblem() < 1000);
		assertFalse("so the report is not due yet",
				WizardPart.startupReportIsDue(StartupProblemCollector.millisSinceLastProblem(), 400));
	}

	/** A problem that arrives after the window is up must be in the report. */
	@Test
	public void testAProblemArrivingLateIsStillReported() {
		StartupProblemCollector.install();

		// The window is up. Only now does the socket adapter get around to its occupied port.
		BasicLogger.log("Localhost port 9876 is already in use", LogLevel.ERROR);

		assertTrue("the late problem is collected", StartupProblemCollector.current().stream()
				.anyMatch(problem -> problem.message().contains("9876")));
	}
}
