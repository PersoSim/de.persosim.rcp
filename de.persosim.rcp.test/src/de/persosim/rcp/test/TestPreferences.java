package de.persosim.rcp.test;

import java.util.HashMap;
import java.util.Map;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.utils.PreferenceAccessor;

/**
 * An in-memory preference store for the UI tests. The wizard panels read their settings through
 * {@link PersoSimPreferenceManager} (the signature settings, the file dialog's last path, …), which
 * has no accessor outside the running application. A test that builds such a panel has to provide one.
 * Otherwise it depends on whichever other test class installed one first.
 * <p>
 * {@link PersoSimPreferenceManager} keeps the first accessor of the JVM, so this store is only
 * effective when nothing else was installed before. Tests must therefore not assert on
 * {@link #values()} but go through the manager, as the code under test does.
 */
public final class TestPreferences {

	private static final Map<String, String> VALUES = new HashMap<>();

	private TestPreferences() {
		// utility class
	}

	/** Installs the store if the JVM has none yet. Safe to call repeatedly. */
	public static void install() {
		PersoSimPreferenceManager.setPreferenceAccessorIfNotAvailable(new PreferenceAccessor() {

			@Override
			public void set(String key, String value) {
				VALUES.put(key, value);
			}

			@Override
			public String get(String key) {
				return VALUES.get(key);
			}
		});
	}

	/** @return the stored values, empty when another accessor was installed first */
	public static Map<String, String> values() {
		return VALUES;
	}
}
