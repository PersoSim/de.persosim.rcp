package de.persosim.rcp.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.driver.connector.CommManager;
import de.persosim.driver.connector.CommProvider;
import de.persosim.driver.connector.IfdComm;
import de.persosim.driver.connector.VirtualDriverComm;
import de.persosim.driver.connector.pcsc.PcscListener;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.utils.PreferenceAccessor;

/**
 * Tests how the wizard reads the persisted technology: which reader type and which comm the
 * preferences yield, including the fallbacks for a missing or unknown value.
 */
public class PreferencesHelperTest {

	/** In-memory preferences, so the test does not touch the real ones. */
	private static final Map<String, String> PREFERENCES = new HashMap<>();

	/** Comm the test provider offers under its own name. No other provider knows it. */
	private static final String TEST_COMM_NAME = "TestComm";

	private static IfdComm testComm;



	@BeforeClass
	public static void setUpClass() {
  IfdComm fallbackComm;
  CommProvider provider;
		// The manager keeps the first accessor of the JVM. Surefire forks per module, so this is ours.
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new PreferenceAccessor() {

			@Override
			public void set(String key, String value) {
				PREFERENCES.put(key, value);
			}

			@Override
			public String get(String key) {
				return PREFERENCES.get(key);
			}
		});

		// A comm under a name only this test uses, plus a stand-in for the default comm: the manager's
		// built-in provider creates a real VirtualDriverComm where the driver is available and returns
		// null where it is not. The stub covers the latter, so the fallback test works either way.
		testComm = new TestComm(TEST_COMM_NAME);
		fallbackComm = new TestComm(VirtualDriverComm.NAME);
		provider = type -> {
			if (type == null) {
				return fallbackComm;
			}
			return TEST_COMM_NAME.equals(type) ? testComm : null;
		};
		CommManager.addCommProvider(provider);
	}

	@Before
	public void setUp() {
		PREFERENCES.clear();
	}

	/** A stored reader type is used as it is. */
	@Test
	public void testStoredReaderType() {
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_READER_TYPE,
				PreferenceConstants.ReaderType.STANDARD.name());

		assertEquals(PreferenceConstants.ReaderType.STANDARD, PreferencesHelper.getReaderType());
	}

	/** Without a stored value the default reader type applies. */
	@Test
	public void testMissingReaderTypeFallsBackToTheDefault() {
		assertEquals(PreferenceConstants.PREF_READER_TYPE_DEFAULT, PreferencesHelper.getReaderType());
	}

	/** An unknown or empty value must not break the wizard either. */
	@Test
	public void testUnknownReaderTypeFallsBackToTheDefault() {
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_READER_TYPE, "NoSuchReader");
		assertEquals(PreferenceConstants.PREF_READER_TYPE_DEFAULT, PreferencesHelper.getReaderType());

		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_READER_TYPE, "");
		assertEquals(PreferenceConstants.PREF_READER_TYPE_DEFAULT, PreferencesHelper.getReaderType());
	}

	/** The stored comm type is resolved through the {@link CommManager}. */
	@Test
	public void testStoredCommType() {
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_COMM_TYPE, TEST_COMM_NAME);

		assertSame(testComm, PreferencesHelper.getComm());
	}

	/**
	 * An unknown comm type falls back to the default comm. Asserted by its name, not by identity:
	 * depending on the environment the fallback is either the real {@link VirtualDriverComm} created by
	 * the {@link CommManager}'s built-in provider or the stub of this test, which steps in when that
	 * creation fails (no driver available).
	 */
	@Test
	public void testUnknownCommTypeFallsBackToTheDefault() {
		PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_COMM_TYPE, "NoSuchComm");

		IfdComm comm = PreferencesHelper.getComm();

		assertNotNull("a comm has to be returned even for an unknown type", comm);
		assertEquals(VirtualDriverComm.NAME, comm.getName());
	}

	/** Comm implementation just answering its name. Nothing here starts a connection. */
	private static class TestComm implements IfdComm {

		private final String name;

		TestComm(String name) {
			this.name = name;
		}

		@Override
		public void setListeners(java.util.List<PcscListener> listeners) {
			// nothing to do
		}

		@Override
		public void start() {
			// nothing to do
		}

		@Override
		public void stop() {
			// nothing to do
		}

		@Override
		public void reset() {
			// nothing to do
		}

		@Override
		public String getName() {
			return name;
		}

		@Override
		public String getUserString() {
			return getName();
		}

		@Override
		public boolean isRunning() {
			return false;
		}
	}
}
