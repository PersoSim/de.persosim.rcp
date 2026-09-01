package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Which document type carries the two residence-permit data groups DG19/DG20. Display-free: it is a rule
 * about a code, not about widgets.
 * <p>
 * Source is BSI TR-03127, where DG19/DG20 are defined for the eAT ("Nebenbestimmungen I/II") and unused on
 * the identity card. The three eAT document types are AR (residence title under AufenthG), AF (residence
 * card for family members of a Union citizen) and AS (residence permit for Swiss nationals).
 */
public class ResidencePermitTypeTest {

	/** The three document types of a residence permit. */
	@Test
	public void testTheResidencePermitTypes() {
		for (String code : new String[] { "AR", "AF", "AS" }) {
			assertTrue(code + " is no residence permit", EIDPanel.isResidencePermitType(code));
		}
	}

	/** Every other card type has neither data group. */
	@Test
	public void testTheOtherTypes() {
		for (String code : new String[] { "ID", "UB" }) {
			assertFalse(code + " counts as a residence permit", EIDPanel.isResidencePermitType(code));
		}
	}

	/** A code the dropdown does not know is no residence permit. Free text decides nothing here. */
	@Test
	public void testAnUnknownCode() {
		for (String code : new String[] { "AX", "XX", "A", "ARR", "" }) {
			assertFalse("'" + code + "' counts as a residence permit",
					EIDPanel.isResidencePermitType(code));
		}
	}

	/** The field's content is compared as it is entered: trimmed and regardless of case. */
	@Test
	public void testHowTheFieldContentIsRead() {
		assertTrue(EIDPanel.isResidencePermitType(" AR "));
		assertTrue(EIDPanel.isResidencePermitType("ar"));
		assertTrue(EIDPanel.isResidencePermitType("aF"));
		assertFalse(EIDPanel.isResidencePermitType("id"));
	}

	/** No profile, no type, and no exception either. */
	@Test
	public void testNoType() {
		assertFalse(EIDPanel.isResidencePermitType(null));
		assertFalse(EIDPanel.isResidencePermitType("   "));
	}
}
