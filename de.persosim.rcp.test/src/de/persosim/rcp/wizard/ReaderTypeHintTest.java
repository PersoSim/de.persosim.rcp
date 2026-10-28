package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.preferences.PreferenceConstants.ReaderType;

/**
 * Whether the Technology Selection page shows its hint after a change of the reader: an application using the reader
 * (the AusweisApp, for instance) may keep the reader and its type while a process runs, so switching between Basic
 * and Standard Reader, or between Virtual PCSC Driver and Remote IFD, needs that process started anew. Display-free:
 * the rule only.
 */
public class ReaderTypeHintTest {

	private static final String VIRTUAL = PreferenceConstants.PREF_COMM_TYPE_VIRTUAL;
	private static final String REMOTE = PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET;

	@Test
	public void testTheVirtualDriverShowsTheHint() {
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(VIRTUAL, VIRTUAL, ReaderType.BASIC, ReaderType.STANDARD));
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(VIRTUAL, VIRTUAL, ReaderType.STANDARD, ReaderType.BASIC));
	}

	@Test
	public void testRemoteIfdShowsTheHint() {
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(REMOTE, REMOTE, ReaderType.BASIC, ReaderType.STANDARD));
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(REMOTE, REMOTE, ReaderType.STANDARD, ReaderType.BASIC));
	}

	/** The second event of a radio change, or a click on the option already chosen: nothing changed. */
	@Test
	public void testTheSameReaderTypeNeedsNoHint() {
		assertNull(TechnologySelection.readerTypeHint(VIRTUAL, VIRTUAL, ReaderType.STANDARD, ReaderType.STANDARD));
		assertNull(TechnologySelection.readerTypeHint(REMOTE, REMOTE, ReaderType.BASIC, ReaderType.BASIC));
	}

	/** Between the two technologies with a PC/SC reader the application has to find the card elsewhere. */
	@Test
	public void testSwitchingBetweenVirtualDriverAndRemoteIfdShowsTheHint() {
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(VIRTUAL, REMOTE, ReaderType.STANDARD, ReaderType.BASIC));
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(REMOTE, VIRTUAL, ReaderType.BASIC, ReaderType.BASIC));
		assertEquals(TechnologySelection.READER_TYPE_HINT,
				TechnologySelection.readerTypeHint(VIRTUAL, REMOTE, ReaderType.STANDARD, ReaderType.STANDARD));
	}

	/** To or from a technology without reader types there is nothing the hint describes. */
	@Test
	public void testATechnologyWithoutReaderTypesNeedsNoHint() {
		assertNull(TechnologySelection.readerTypeHint(PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD, VIRTUAL,
				ReaderType.EXTERNAL, ReaderType.BASIC));
		assertNull(TechnologySelection.readerTypeHint(REMOTE, PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA,
				ReaderType.STANDARD, ReaderType.EXTERNAL));
	}

	/** vsmartcard and CL Verify have no Basic or Standard Reader. */
	@Test
	public void testTechnologiesWithoutReaderTypesNeedNoHint() {
		assertNull(TechnologySelection.readerTypeHint(PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD,
				PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD, ReaderType.EXTERNAL, ReaderType.EXTERNAL));
		assertNull(TechnologySelection.readerTypeHint(PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA,
				PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA, ReaderType.EXTERNAL, ReaderType.EXTERNAL));
	}
}
