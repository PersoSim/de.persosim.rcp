package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.HexString;

/**
 * The text a data group is shown with where it cannot be edited: the Retrieved Data of the Simulation
 * page, and every value field outside edit mode. Needs no display: it is a rule about bytes, not widgets.
 * <p>
 * It has to keep the two views of DG17 consistent: the Profile Selection page shows an address through the
 * structured {@link PlaceEditPanel}, the Simulation page as this one line, and the two must not say
 * different things about the same card. All contents below are taken from the shipped profiles.
 */
public class DataGroupTextTest {

	/** DG17 of {@code ProfileNPA01}: street, city, country and ZIP, but no region. */
	private static final String ADDRESS = "712D302BAA120C10484549444553545241E1BA9E45203137AB070C054BC3964C4E"
			+ "AD03130144AE0713053531313437";
	/** DG17 of {@code ProfileSP07}: the place is there with all five parts, every one of them empty. */
	private static final String EMPTY_ADDRESS = "71163014AA020C00AB020C00AC020C00AD021300AE021300";
	/** DG5 of {@code ProfileNPA01} and of {@code ProfileSP07}: a data group with a single value. */
	private static final String FAMILY_NAME = "650C0C0A4D55535445524D414E4E";
	private static final String EMPTY_FAMILY_NAME = "65020C00";
	/** DG18 of {@code ProfileNPA01}: an octet string, not text. */
	private static final String MUNICIPALITY_ID = "7209040702760503150000";

	/** An ordinary address reads as its parts, separated. */
	@Test
	public void testAnAddressReadsAsItsParts() {
		assertEquals("HEIDESTRAẞE 17, KÖLN, D, 51147", text(ADDRESS));
	}

	/**
	 * A place whose parts are all empty reads as empty, not as the separators between
	 * them. Anything else would contradict the Profile Selection page, which shows that very place as a
	 * ticked "Free Text Place" with an empty text field.
	 */
	@Test
	public void testAPlaceWithoutAnyContentReadsAsEmpty() {
		assertEquals("", text(EMPTY_ADDRESS));
	}

	/** A data group with one value is that value, and an empty one is empty, not a separator. */
	@Test
	public void testASingleValue() {
		assertEquals("MUSTERMANN", text(FAMILY_NAME));
		assertEquals("", text(EMPTY_FAMILY_NAME));
	}

	/** An octet string (the municipality id, DG18) is shown as hex. */
	@Test
	public void testAnOctetStringIsShownAsHex() {
		assertEquals("02760503150000", text(MUNICIPALITY_ID));
	}

	private static String text(String contentAsHex) {
		TlvDataObject data = TlvDataObjectFactory.createTLVDataObject(HexString.toByteArray(contentAsHex));
		return EIDPanel.readableValue(data);
	}
}
