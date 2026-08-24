package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.persosim.simulator.checkers.PasswordChecker.PasswordType;

/**
 * Tests which password the type selector of the Simulation page shows and when it may be operated:
 * while the running simulation asks for a concrete password the scenario decides the type (the
 * selector shows it and is read-only), and only where nothing is asked for is it the user's choice.
 * Needs no display: both rules are decisions, not widgets.
 */
public class PasswordTypeSelectionTest {

	/** The prompts of the three requests name their password, whatever the wording around it. */
	@Test
	public void testEveryRequestedPasswordIsRecognised() {
		assertEquals(PasswordType.PIN, AutoPasswordPanel.passwordTypeOf("Enter PIN"));
		assertEquals(PasswordType.CAN, AutoPasswordPanel.passwordTypeOf("Enter CAN"));
		assertEquals(PasswordType.PUK, AutoPasswordPanel.passwordTypeOf("Enter PUK"));
		assertEquals("the prompt is read case-insensitively", PasswordType.CAN,
				AutoPasswordPanel.passwordTypeOf("please enter can:"));
		assertEquals("a Change-PIN flow still asks for the PIN", PasswordType.PIN,
				AutoPasswordPanel.passwordTypeOf("Enter NEW PIN"));
	}

	/** The PUK wins over the PIN: "Enter PUK to unblock the PIN" asks for the PUK. */
	@Test
	public void testThePasswordAskedForWinsOverTheOneMentioned() {
		assertEquals(PasswordType.PUK, AutoPasswordPanel.passwordTypeOf("Enter PUK to unblock the PIN"));
		assertEquals(PasswordType.CAN, AutoPasswordPanel.passwordTypeOf("Enter CAN before the PIN"));
	}

	/** A text asking for no password leaves the type open. The reader shows something else. */
	@Test
	public void testAPromptWithoutAPasswordDecidesNothing() {
		assertEquals(PasswordType.UNKNOWN, AutoPasswordPanel.passwordTypeOf(null));
		assertEquals(PasswordType.UNKNOWN, AutoPasswordPanel.passwordTypeOf(""));
		assertEquals(PasswordType.UNKNOWN, AutoPasswordPanel.passwordTypeOf("Please wait"));
	}

	/** While a password is requested the selector is locked, whichever of the three it is. */
	@Test
	public void testARequestedPasswordLocksTheSelector() {
		for (PasswordType type : new PasswordType[] { PasswordType.PIN, PasswordType.CAN, PasswordType.PUK }) {
			assertFalse("the " + type + " request has to lock the selector",
					AutoPasswordPanel.typeSelectorEnabled(true, type));
		}
	}

	/** Without a request the type is the user's choice, so a value can be saved for it beforehand. */
	@Test
	public void testWithoutARequestTheChoiceIsTheUsers() {
		assertTrue(AutoPasswordPanel.typeSelectorEnabled(true, PasswordType.UNKNOWN));
	}

	/** Another reader type does not use this panel at all, so nothing there is operable. */
	@Test
	public void testNothingIsOperableWithoutTheStandardReader() {
		assertFalse(AutoPasswordPanel.typeSelectorEnabled(false, PasswordType.UNKNOWN));
		assertFalse(AutoPasswordPanel.typeSelectorEnabled(false, PasswordType.PIN));
	}
}
