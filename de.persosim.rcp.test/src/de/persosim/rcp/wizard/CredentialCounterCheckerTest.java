package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.checkers.FieldCheckResult;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.ValueChecker;
import de.persosim.simulator.protocols.Tr03110;

/**
 * The counter fields of the Credentials view: digits only, and a warning for a PIN with more than the 3 tries
 * of BSI TR-03127, since a terminal like the AusweisApp cannot read such a counter after a wrong PIN. Needs no
 * display: the rule is a static decision.
 */
public class CredentialCounterCheckerTest {

	private static FieldCheckResult pin(String triesLeft) {
		return CredentialPanel.counterChecker(Tr03110.ID_PIN).check(triesLeft);
	}

	@Test
	public void testUpToThreePinTriesAreFine() {
		for (String value : new String[] { "0", "1", "2", "3" }) {
			assertEquals(value, State.OK, pin(value).getState());
		}
	}

	@Test
	public void testMoreThanThreePinTriesAreAWarning() {
		for (String value : new String[] { "4", "7", "15" }) {
			FieldCheckResult result = pin(value);
			assertEquals(value, State.WARNING, result.getState());
			assertEquals(value, CredentialPanel.MORE_THAN_THREE_TRIES, result.getReason());
		}
	}

	/** Saved as entered: a warning, not an error, because other test tools read any 63CX. */
	@Test
	public void testItIsNoError() {
		assertEquals(State.WARNING, pin("7").getState());
	}

	@Test
	public void testSomethingThatIsNoNumberIsStillAnError() {
		assertEquals(State.ERROR, pin("x").getState());
		assertEquals(State.ERROR, pin("7x").getState());
	}

	/** The PUK's reset counter is no PIN retry counter: 10 is what every offered profile ships. */
	@Test
	public void testThePukResetCounterHasNoSuchLimit() {
		ValueChecker puk = CredentialPanel.counterChecker(Tr03110.ID_PUK);
		assertEquals(State.OK, puk.check("10").getState());
		assertEquals(State.OK, puk.check("15").getState());
		assertEquals(State.ERROR, puk.check("x").getState());
	}
}
