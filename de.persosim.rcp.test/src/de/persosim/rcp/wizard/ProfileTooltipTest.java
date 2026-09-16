package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.ProfilePurpose;

/**
 * Tests the two tooltips of the Profile Selection page that describe the selected profile: the dropdown in
 * the left panel and the Retrieved Data header. Display-free: both are rules about text.
 * <p>
 * The text comes from {@link ProfilePurpose} in the core, which the generated profile overview prints as
 * well, so the page and the document cannot disagree.
 */
public class ProfileTooltipTest {

	private static final String NPA_01 = ProfileId.NPA_01.fileName();
	private static final String[] OFFERED = { NPA_01, ProfileId.NPA_02.fileName() };

	/** The dropdown names the selected profile and says what it is for. */
	@Test
	public void testTheDropdownExplainsTheSelectedProfile() {
		String tooltip = ProfileSelection.profileComboTooltip(NPA_01, OFFERED);

		assertTrue("the profile is not named: " + tooltip, tooltip.startsWith(NPA_01 + "\n\n"));
		assertTrue("the purpose is missing: " + tooltip, tooltip.endsWith(ProfilePurpose.of(NPA_01)));
	}

	/** Every profile the dropdown can offer really has something to say. */
	@Test
	public void testEveryOfferedProfileIsExplained() {
		for (ProfileId profile : ProfileId.values()) {
			String purpose = ProfilePurpose.of(profile);
			if (purpose == null) {
				continue; // not offered anywhere (the reference card)
			}
			assertTrue(profile.id() + " is not explained",
					ProfileSelection.profileComboTooltip(profile.fileName(), OFFERED).contains(purpose));
		}
	}

	/** Without a selection, and for a profile made by hand, the dropdown lists the profiles it offers. */
	@Test
	public void testWithoutASelectionTheOfferIsListed() {
		assertEquals("Available profiles: " + NPA_01 + ", " + ProfileId.NPA_02.fileName(),
				ProfileSelection.profileComboTooltip(null, OFFERED));
		assertEquals("Available profiles: " + NPA_01 + ", " + ProfileId.NPA_02.fileName(),
				ProfileSelection.profileComboTooltip("my-own.perso", OFFERED));
		assertEquals("Available profiles: ", ProfileSelection.profileComboTooltip(null, new String[0]));
	}

	/** The header says what the profile is for, whether or not its title had to be shortened. */
	@Test
	public void testTheHeaderExplainsTheShownProfile() {
		String purpose = ProfilePurpose.of(NPA_01);

		assertEquals(purpose, RetrievedDataPanel.headerTooltip(null, purpose));
		assertEquals("Retrieved Data - nPA_01 (" + NPA_01 + ")\n\n" + purpose,
				RetrievedDataPanel.headerTooltip("Retrieved Data - nPA_01 (" + NPA_01 + ")", purpose));
	}

	/** Without a purpose the header keeps what it said before: the full title, else what the panel is. */
	@Test
	public void testTheHeaderWithoutAPurpose() {
		assertEquals("Retrieved Data - own (own.perso)",
				RetrievedDataPanel.headerTooltip("Retrieved Data - own (own.perso)", null));
		assertTrue(RetrievedDataPanel.headerTooltip(null, null).startsWith("Displayed data read from"));
		assertTrue(RetrievedDataPanel.headerTooltip(null, "  ").startsWith("Displayed data read from"));
	}
}
