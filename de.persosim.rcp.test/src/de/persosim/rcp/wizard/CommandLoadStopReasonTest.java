package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * What the log says when a profile loaded by a command stops the running simulation. Display-free: the text is
 * a decision, not a widget.
 */
public class CommandLoadStopReasonTest {

	/** Loaded through the remote control: the line names the PersoSimController and the loaded profile. */
	@Test
	public void testARemoteCallNamesTheController() {
		String reason = ProcessWizard.stopReasonForLoadedProfile("nPA_03_J-MUSTERMANN.perso", true);

		assertTrue(reason, reason.startsWith("Simulation stopped"));
		assertTrue(reason, reason.contains("PersoSimController"));
		assertTrue(reason, reason.contains("'nPA_03_J-MUSTERMANN.perso'"));
		assertTrue("the reason is missing: " + reason, reason.contains("no longer belongs to the selected profile"));
	}

	/** Loaded by another command (the log window's "Load Profile", the console): the controller is not blamed. */
	@Test
	public void testAnotherCommandDoesNotNameTheController() {
		String reason = ProcessWizard.stopReasonForLoadedProfile("own.perso", false);

		assertFalse(reason, reason.contains("PersoSimController"));
		assertTrue(reason, reason.contains("loadperso command"));
		assertTrue(reason, reason.contains("'own.perso'"));
	}
}
