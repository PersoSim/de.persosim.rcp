package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * The order the shipped profiles are offered in is the same on every system. Display-free: the order is a
 * decision, not a widget.
 */
public class ProfileOrderTest {

	/**
	 * The order Files.walk returns the profiles on ext4, taken from a copy of the profile directory. On NTFS the
	 * same call returns them alphabetically, so an unsorted list only appears shuffled on Linux.
	 */
	private static final List<String> EXT4_ORDER = List.of("nPA_09_UNDER-16.perso",
			"SP_05_PROTOCOL_CA_NOT_SUPPORTED.perso", "nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso",
			"UB_01_M-MUSTERMANN.perso", "eAT_04_A-MACDIARMID.perso", "DefaultPersoGt.perso", "nPA_11_EXPIRED.perso",
			"SP_03_PROTOCOL_CAV2_ONLY.perso", "nPA_02_A-MUSTERMANN.perso", "eAT_01_K-SATO.perso",
			"nPA_10_LONG-FIELDS.perso", "UB_03_M-GARCIA-LOPEZ.perso", "nPA_01_E-MUSTERMANN.perso");

	/** What Windows shows for the same files: alphabetical, ignoring case. */
	private static final List<String> WINDOWS_ORDER = List.of("DefaultPersoGt.perso", "eAT_01_K-SATO.perso",
			"eAT_04_A-MACDIARMID.perso", "nPA_01_E-MUSTERMANN.perso", "nPA_02_A-MUSTERMANN.perso",
			"nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso", "nPA_09_UNDER-16.perso", "nPA_10_LONG-FIELDS.perso",
			"nPA_11_EXPIRED.perso", "SP_03_PROTOCOL_CAV2_ONLY.perso", "SP_05_PROTOCOL_CA_NOT_SUPPORTED.perso",
			"UB_01_M-MUSTERMANN.perso", "UB_03_M-GARCIA-LOPEZ.perso");

	/** Whatever order the file system answers in, the profiles come out as Windows shows them. */
	@Test
	public void testTheFileSystemOrderDoesNotMatter() {
		assertEquals(WINDOWS_ORDER, sorted(EXT4_ORDER));
		assertEquals(WINDOWS_ORDER, sorted(WINDOWS_ORDER));
	}

	/** Lower case does not sort behind upper case, as a plain string comparison would have it on Linux. */
	@Test
	public void testCaseIsIgnored() {
		assertEquals(List.of("eAT_01.perso", "nPA_01.perso", "SP_01.perso", "UB_01.perso"),
				sorted(List.of("UB_01.perso", "SP_01.perso", "nPA_01.perso", "eAT_01.perso")));
	}

	/** Two names differing only in case still have a fixed order, so the result does not depend on the input. */
	@Test
	public void testTheOrderIsTotal() {
		assertEquals(sorted(List.of("profile.perso", "Profile.perso")),
				sorted(List.of("Profile.perso", "profile.perso")));
	}

	private static List<String> sorted(List<String> names) {
		List<Path> paths = new ArrayList<>();
		for (String name : names) {
			paths.add(Path.of("profiles", name));
		}
		paths.sort(ProfileSelection.PROFILE_ORDER);
		return paths.stream().map(path -> path.getFileName().toString()).toList();
	}
}
