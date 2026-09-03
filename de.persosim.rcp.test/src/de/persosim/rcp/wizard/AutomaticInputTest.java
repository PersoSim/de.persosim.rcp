package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * "Automatic Input" of the Simulation page: what it answers and how it affects the OK button. Both are
 * decisions, so this test needs no display.
 * <p>
 * The checkbox may be switched while the simulation runs and takes effect at once, so the two rules below
 * have to hold at any time, not only before the start.
 */
public class AutomaticInputTest {

	/** With the box checked, a prompt naming a password is answered without the user. */
	@Test
	public void testACheckedBoxAnswersTheThreePasswords() {
		assertTrue(AutoPasswordPanel.answersAutomatically(true, false, "Enter PIN"));
		assertTrue(AutoPasswordPanel.answersAutomatically(true, false, "Enter CAN"));
		assertTrue(AutoPasswordPanel.answersAutomatically(true, false, "Enter PUK"));
		// The type is the scenario's decision, also where the prompt mentions a second password.
		assertTrue(AutoPasswordPanel.answersAutomatically(true, false, "Enter PUK to unblock the PIN"));
	}

	/** Unchecked, nothing is ever answered. The user enters and confirms it. */
	@Test
	public void testAnUncheckedBoxAnswersNothing() {
		assertFalse(AutoPasswordPanel.answersAutomatically(false, false, "Enter PIN"));
		assertFalse(AutoPasswordPanel.answersAutomatically(false, false, "Enter PUK"));
	}

	/**
	 * A new password is never answered: it is not stored anywhere, so there is nothing to submit, neither
	 * for a "NEW PIN" prompt nor during a Change PIN process.
	 */
	@Test
	public void testANewPasswordIsNeverAnswered() {
		assertFalse("a new PIN is nowhere stored",
				AutoPasswordPanel.answersAutomatically(true, false, "Enter NEW PIN"));
		assertFalse("nothing is submitted during a Change PIN process",
				AutoPasswordPanel.answersAutomatically(true, true, "Enter PIN"));
	}

	/** A prompt asking for no password decides nothing, so nothing is answered either. */
	@Test
	public void testAPromptAskingForNothingIsNotAnswered() {
		assertFalse(AutoPasswordPanel.answersAutomatically(true, false, "Please wait"));
		assertFalse(AutoPasswordPanel.answersAutomatically(true, false, ""));
		assertFalse(AutoPasswordPanel.answersAutomatically(true, false, null));
	}

	/** The OK button follows the checkbox: checked disables it, unchecked enables it. */
	@Test
	public void testOkFollowsTheCheckbox() {
		assertFalse("with automatic input there is nothing to press OK for",
				AutoPasswordPanel.entryAllowed(true, true));
		assertTrue("without it the user enters and confirms the password",
				AutoPasswordPanel.entryAllowed(true, false));
	}

	/** A reader type without password entry has no enabled OK either, whatever the checkbox says. */
	@Test
	public void testWithoutTheStandardReaderNothingIsEntered() {
		assertFalse(AutoPasswordPanel.entryAllowed(false, false));
		assertFalse(AutoPasswordPanel.entryAllowed(false, true));
	}
}
