package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.List;

import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.ProviderBc;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.ProfileEAT01;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.perso.ProfileSP01;
import de.persosim.simulator.platform.Layer;

/**
 * How a loaded profile is named wherever the application shows it (the Retrieved Data header, the flow
 * bar's first step, the persist action, the report of an exhausted PUK): its id, followed
 * by the file name. Display-free. It tests a naming rule, not a widget.
 */
public class ProfileLabelTest {

	/** Building a profile deserializes its key material, so the provider has to be there first. */
	@BeforeClass
	public static void setUpCrypto() {
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	/** The case the requirement names: the id, then the file. */
	@Test
	public void testProfileIdAndFile() {
		assertEquals("eAT_01 (eAT_01_K-SATO.perso)",
				RetrievedDataPanel.profileLabel("eAT_01", "eAT_01_K-SATO.perso"));
		assertEquals("nPA_01 (nPA_01_E-MUSTERMANN.perso)",
				RetrievedDataPanel.profileLabel("nPA_01", "nPA_01_E-MUSTERMANN.perso"));
	}

	/** A file whose name says nothing about the profile is named with both, unchanged. */
	@Test
	public void testAFileNameThatDiffersFromTheProfile() {
		assertEquals("nPA_01 (my copy.perso)", RetrievedDataPanel.profileLabel("nPA_01", "my copy.perso"));
	}

	/** If only one part is known, that part is the name, without empty brackets or a stray dash. */
	@Test
	public void testOnlyOnePartKnown() {
		assertEquals("nPA_01_E-MUSTERMANN.perso",
				RetrievedDataPanel.profileLabel(null, "nPA_01_E-MUSTERMANN.perso"));
		assertEquals("nPA_01_E-MUSTERMANN.perso",
				RetrievedDataPanel.profileLabel("  ", "nPA_01_E-MUSTERMANN.perso"));
		assertEquals("nPA_01", RetrievedDataPanel.profileLabel("nPA_01", null));
		assertEquals("nPA_01", RetrievedDataPanel.profileLabel("nPA_01", ""));
	}

	/** Without a profile there is nothing to name. The callers then show their own placeholder. */
	@Test
	public void testNothingKnown() {
		assertEquals("", RetrievedDataPanel.profileLabel(null, null));
		assertEquals("", RetrievedDataPanel.profileLabel("", "   "));
	}

	/**
	 * The name is the profile's id, read from the loaded object through {@link ProfileId}. It is not taken
	 * from the file, and it is not the name of the personalization class, which only repeats the id in Java
	 * spelling ({@code ProfileEAT01} for `eAT_01`).
	 */
	@Test
	public void testTheNameOfALoadedProfileIsItsId() throws Exception {
		assertEquals("nPA_01", RetrievedDataPanel.profileNameOf(new ProfileNPA01()));
		assertEquals("eAT_01", RetrievedDataPanel.profileNameOf(new ProfileEAT01()));
		assertEquals("SP_01", RetrievedDataPanel.profileNameOf(new ProfileSP01()));

		for (ProfileId profile : ProfileId.values()) {
			Personalization perso = (Personalization) profile.clazz().getDeclaredConstructor().newInstance();
			assertEquals(profile + " is not shown under its id", profile.id(),
					RetrievedDataPanel.profileNameOf(perso));
		}
	}

	/**
	 * A profile this build does not know (one a user made by hand) has no id, so it is named by its
	 * personalization class.
	 */
	@Test
	public void testAProfileWithoutAnIdIsNamedByItsClass() {
		Personalization ownMaking = new OwnMaking();
		assertEquals("OwnMaking", RetrievedDataPanel.profileNameOf(ownMaking));
		assertNull("without a profile there is no name", RetrievedDataPanel.profileNameOf(null));
	}

	/** A personalization without a {@link ProfileId} entry, like a profile made by hand. */
	private static class OwnMaking implements Personalization {

		@Override
		public List<Layer> getLayerList() {
			return List.of();
		}

		@Override
		public void initialize() {
			// Nothing to do. This personalization exists to have a class name and no id.
		}
	}
}
