package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * How a loaded profile is named wherever the application shows it: the class stored in the {@code .perso}
 * file, followed by the file name. Display-free. It tests a naming rule, not a widget.
 */
public class ProfileLabelTest {

	/** The case the requirement names: Profile01.perso holds the class Profile01. */
	@Test
	public void testClassAndFile() {
		assertEquals("Profile01 (Profile01.perso)",
				RetrievedDataPanel.profileLabel("Profile01", "Profile01.perso"));
		assertEquals("ProfileAT01 (ProfileAT01.perso)",
				RetrievedDataPanel.profileLabel("ProfileAT01", "ProfileAT01.perso"));
	}

	/** A file whose name says nothing about its class is named with both, unchanged. */
	@Test
	public void testAFileNameThatDiffersFromTheClass() {
		assertEquals("Profile01 (my copy.perso)",
				RetrievedDataPanel.profileLabel("Profile01", "my copy.perso"));
	}

	/** If only one part is known, that part is the name, without empty brackets or a stray dash. */
	@Test
	public void testOnlyOnePartKnown() {
		assertEquals("Profile01.perso", RetrievedDataPanel.profileLabel(null, "Profile01.perso"));
		assertEquals("Profile01.perso", RetrievedDataPanel.profileLabel("  ", "Profile01.perso"));
		assertEquals("Profile01", RetrievedDataPanel.profileLabel("Profile01", null));
		assertEquals("Profile01", RetrievedDataPanel.profileLabel("Profile01", ""));
	}

	/** Without a profile there is nothing to name. The callers then show their own placeholder. */
	@Test
	public void testNothingKnown() {
		assertEquals("", RetrievedDataPanel.profileLabel(null, null));
		assertEquals("", RetrievedDataPanel.profileLabel("", "   "));
	}
}
