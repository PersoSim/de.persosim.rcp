package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult.State;

/**
 * Why "Start Simulation" is greyed out and what its tooltip says then, tested without widgets.
 */
public class StartSimulationReasonTest {

	/** Everything in place: the button may be pressed and its tooltip is its own text. */
	@Test
	public void testNothingBlocksAReadySetup() {
		List<String> reasons = ProcessWizard.startBlockedReasons(false, true, false, State.OK);

		assertTrue("blocked although ready: " + reasons, reasons.isEmpty());
		assertEquals("Start Simulation", ProcessWizard.startTooltip("Start Simulation", reasons));
	}

	/** Unsaved changes in the Retrieved Data are named as such. This is the main case for the tooltip. */
	@Test
	public void testUnsavedChangesAreNamed() {
		List<String> reasons = ProcessWizard.startBlockedReasons(false, true, true, State.OK);

		assertEquals(List.of(ProcessWizard.UNSAVED_CHANGES_REASON), reasons);
		String tooltip = ProcessWizard.startTooltip("Start Simulation", reasons);
		assertTrue("the tooltip does not say why: " + tooltip, tooltip.contains("unsaved changes"));
		assertTrue("the tooltip does not say what to do: " + tooltip, tooltip.contains("\"Done\""));
	}

	/** Without a profile there is nothing to save, so only the missing profile is named. */
	@Test
	public void testAMissingProfileIsNamedInsteadOfUnsavedChanges() {
		assertEquals(List.of(ProcessWizard.NO_PROFILE_REASON),
				ProcessWizard.startBlockedReasons(false, false, true, State.OK));
	}

	/** The technology's configuration is a reason of its own, with red and yellow reported separately. */
	@Test
	public void testTheTechnologyConfigurationIsNamed() {
		assertEquals(List.of(ProcessWizard.TECHNOLOGY_ERROR_REASON),
				ProcessWizard.startBlockedReasons(false, true, false, State.ERROR));
		assertEquals(List.of(ProcessWizard.TECHNOLOGY_WARNING_REASON),
				ProcessWizard.startBlockedReasons(false, true, false, State.WARNING));
	}

	/** Several reasons at once are all listed, in the order of the wizard's pages. */
	@Test
	public void testEveryReasonIsListed() {
		List<String> reasons = ProcessWizard.startBlockedReasons(false, true, true, State.ERROR);

		assertEquals(List.of(ProcessWizard.UNSAVED_CHANGES_REASON, ProcessWizard.TECHNOLOGY_ERROR_REASON), reasons);
		String tooltip = ProcessWizard.startTooltip("Start Simulation", reasons);
		for (String reason : reasons) {
			assertTrue("the tooltip lacks '" + reason + "'", tooltip.contains(reason));
		}
	}

	/** A running simulation can always be stopped, whatever else is the case. */
	@Test
	public void testARunningSimulationIsNeverBlocked() {
		assertTrue(ProcessWizard.startBlockedReasons(true, false, true, State.ERROR).isEmpty());
	}
}
