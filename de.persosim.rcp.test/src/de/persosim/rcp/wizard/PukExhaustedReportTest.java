package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests the Credential Status report once the PUK's reset counter has reached 0: the PUK is used up and
 * the PIN cannot be unblocked, but the card itself stays usable (PACE with PIN, CAN or MRZ still works),
 * so the report must not say otherwise. Display-free: it tests wording, not a widget.
 */
public class PukExhaustedReportTest {

	private static final String MESSAGE = CredentialStatusPanel.PUK_USED_UP_MESSAGE;

	/** The report says what happened: the counter is at 0. */
	@Test
	public void testTheReportNamesTheCounter() {
		assertTrue("the counter is not named: " + MESSAGE, MESSAGE.contains("reset counter of the PUK"));
		assertTrue("the value 0 is not named: " + MESSAGE, MESSAGE.contains("reached 0"));
	}

	/** And what follows from it: the PUK is gone, so a blocked PIN stays blocked. */
	@Test
	public void testTheReportSaysWhatIsLost() {
		assertTrue("the consequence is not named: " + MESSAGE,
				MESSAGE.contains("The PUK is used up, so the PIN cannot be unblocked any more."));
	}

	/** The report must not claim the profile is unusable. Only the PUK is forfeit. */
	@Test
	public void testTheReportDoesNotDeclareTheProfileUnusable() {
		assertFalse("the report declares the profile unusable: " + MESSAGE, MESSAGE.contains("no longer be used"));
		assertFalse("the report still continues after a colon: " + MESSAGE, MESSAGE.contains(":"));
	}
}
