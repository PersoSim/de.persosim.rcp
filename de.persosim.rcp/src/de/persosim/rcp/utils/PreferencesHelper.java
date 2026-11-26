package de.persosim.rcp.utils;

import de.persosim.driver.connector.CommManager;
import de.persosim.driver.connector.IfdComm;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.PreferenceConstants;

public class PreferencesHelper {

	private PreferencesHelper() {
		// hide public constructor
	}

	@SuppressWarnings("java:S1166") // without a stored value the default reader type is used
	public static PreferenceConstants.ReaderType getReaderType() {
		String prefLastReaderType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_READER_TYPE);
		PreferenceConstants.ReaderType lastReaderType;
		try {
			lastReaderType = PreferenceConstants.ReaderType.valueOf(prefLastReaderType);
		} catch (IllegalArgumentException | NullPointerException e) {
			lastReaderType = PreferenceConstants.PREF_READER_TYPE_DEFAULT;
		}
		return lastReaderType;
	}

	public static IfdComm getComm() {
		String prefLastCommType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
		IfdComm lastComm = CommManager.getCommForType(prefLastCommType);
		if (lastComm == null) {
			lastComm = CommManager.getDefaultComm();
		}
		return lastComm;
	}
}
