package de.persosim.rcp.wizard;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests the Credential Status report once the PUK's reset counter has reached 0: the PUK is used up, the
 * PIN cannot be unblocked and the profile is at the end of its life. Display-free: it tests wording, not
 * a widget.
 */
public class PukExhaustedReportTest {

	private static final String CLASS_NAME = "Profile12";
	private static final String FILE_NAME = "nPA_12_SUPPORTED_CHARACTERS_1.perso";

	/** The report says what happened: the counter is at 0. */
	@Test
	public void testTheReportNamesTheCounter() {
		String message = CredentialStatusPanel.profileUnusableMessage(CLASS_NAME, FILE_NAME);

		assertTrue("the counter is not named: " + message, message.contains("reset counter of the PUK"));
		assertTrue("the value 0 is not named: " + message, message.contains("0"));
	}

	/** Also names the profile: the class stored in the file and the file name, as in the header. */
	@Test
	public void testTheReportNamesTheProfileClassAndFile() {
		String message = CredentialStatusPanel.profileUnusableMessage(CLASS_NAME, FILE_NAME);

		assertTrue("the profile is not named as class and file: " + message,
				message.contains(CLASS_NAME + " (" + FILE_NAME + ")"));
		assertTrue("the report does not say the profile is unusable: " + message,
				message.contains("can no longer be used"));
	}

	/** If only the file is known, it is named alone. */
	@Test
	public void testOnlyTheFileIsNamedWhereTheClassIsUnknown() {
		String message = CredentialStatusPanel.profileUnusableMessage(null, FILE_NAME);

		assertTrue("the file is not named: " + message, message.contains(FILE_NAME));
		assertTrue("the report does not say the profile is unusable: " + message,
				message.contains("can no longer be used"));
	}

	/** Nothing known about the profile: the report still reads as a sentence, without a stray gap. */
	@Test
	public void testTheReportReadsWithoutAProfileName() {
		String message = CredentialStatusPanel.profileUnusableMessage(null, null);

		assertTrue("the sentence does not read: " + message,
				message.contains("the selected profile can no longer be used"));
	}
}
