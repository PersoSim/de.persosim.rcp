package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;
import de.persosim.simulator.utils.HexString;

/**
 * Tests the DG17 (Address) panel: whether the individual fields can show a loaded address at all and
 * what happens when they cannot (the panel then falls back to a ticked "Free Text Place" so that it does
 * not show an empty address). Also covers the "Mapping not possible" dialog, whose "Use old values" has
 * to keep the existing free text unchanged.
 */
public class PlaceEditPanelTest extends SwtTestSupport {

	/** A free-text place: DG17 containing A1 containing a UTF8String. */
	private static final String FREE_TEXT = "7511A10F0C0D536F6D6520706C61636520583F";
	/** A place whose tags the individual fields do not know. */
	private static final String UNKNOWN_TAGS = "750A30088F0641424344454 6";
	/** A DG17 that is not even valid TLV. */
	private static final String GARBAGE = "750400010203";
	/**
	 * An empty data group as {@code ProfileSP07} ships it: the place is there with all five of
	 * its parts, and every one of them is empty.
	 */
	private static final String EMPTY_DATA_GROUP = "71163014AA020C00AB020C00AC020C00AD021300AE021300";
	/**
	 * A place that has no primitive part at all. Here the raw bytes stay the last resort. */
	private static final String PLACE_WITHOUT_PARTS = "71063004AA00AB00";
	/** DG17 of {@code ProfileNPA01}: street, city, country and ZIP, no region. */
	private static final String STRUCTURED_ADDRESS = "712D302BAA120C10484549444553545241E1BA9E45203137"
			+ "AB070C054BC3964C4EAD03130144AE0713053531313437";
	/** The same address as the free-text variant, i.e. what ticking "Free Text Place" writes. */
	private static final String FREE_TEXT_ADDRESS = "7127A1250C23484549444553545241E1BA9E452031372C204B"
			+ "C3964C4E2C202C20442C203531313437";

	private Shell shell;
	private PlaceEditPanel panel;

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		panel = new PlaceEditPanel(shell, "DG17: Address");
		panel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		panel.setEditable(true);
		shell.setSize(900, 400);
		shell.open();
		pump();
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** A structured address goes into the individual fields, and free text stays off. */
	@Test
	public void testStructuredAddressFillsTheFields() {
		// Built by the panel itself, so the test does not depend on hand-written TLV bytes.
		byte[] structured = structuredContent("KLEINSTR", "KOELN", "", "D", "51147");
		panel.load(null);
		pump();

		panel.load(structured);
		pump();

		assertFalse("free text must not be used for a structured address", isFreeText());
		assertTrue("the street is missing: " + fieldValues(), fieldValues().contains("KLEINSTR"));
		assertTrue("the city is missing: " + fieldValues(), fieldValues().contains("KOELN"));
	}

	/**
	 * @param values street, city, region, country and ZIP
	 * @return the DG17 content the panel writes for these values, i.e. a valid structured place
	 */
	private byte[] structuredContent(String... values) {
		List<Text> fields = textFields();
		for (int i = 0; i < values.length; i++) {
			fields.get(i).setText(values[i]);
		}
		pump();
		return panel.getContent();
	}

	/** A free-text place (A1) is shown as free text, with its content. */
	@Test
	public void testFreeTextPlaceIsShownAsFreeText() {
		load(FREE_TEXT);

		assertTrue("free text has to be ticked", isFreeText());
		assertEquals("Some place X?", freeTextValue());
	}

	/**
	 * A place whose tags the fields do not know would leave every field empty, so it is offered as free
	 * text and nothing of the profile is hidden.
	 */
	@Test
	public void testUnknownTagsFallBackToFreeText() {
		load(UNKNOWN_TAGS);

		assertTrue("free text has to be ticked", isFreeText());
		assertEquals("ABCDEF", freeTextValue());
	}

	/** An unparseable DG17 is shown as hex bytes, not as an empty field. */
	@Test
	public void testUnparseableContentFallsBackToFreeText() {
		load(GARBAGE);

		assertTrue("free text has to be ticked", isFreeText());
		assertFalse("the raw content is missing", freeTextValue().isEmpty());
	}

	/**
	 * A place whose five parts are all empty has nothing readable, so the individual fields cannot
	 * show it: it is offered as free text, and the text field stays empty, as if it had
	 * been cleared by hand. {@code ProfileSP07} ships such a place. Showing the encoded bytes there (the
	 * fallback for a place without any part) would put a hex string in front of the reader where the card
	 * has no content at all.
	 */
	@Test
	public void testAnEmptyDataGroupIsFreeTextWithoutAnyText() {
		load(EMPTY_DATA_GROUP);

		assertTrue("free text has to be ticked", isFreeText());
		assertEquals("the text field below it has to stay empty", "", freeTextValue());
		assertTrue("no individual field may carry anything: " + fieldValues(), fieldValues().isBlank());
	}

	/**
	 * The other half of that rule: a place with no primitive part at all has nothing to show but its
	 * bytes, so those stay. Otherwise content would be lost silently.
	 */
	@Test
	public void testAPlaceWithoutAnyPartStillShowsItsBytes() {
		load(PLACE_WITHOUT_PARTS);

		assertTrue("free text has to be ticked", isFreeText());
		assertEquals("the raw bytes belong in the field", "AA00AB00", freeTextValue());
	}

	/**
	 * Ticking "Free Text Place" changes the encoding of the data group, and unticking it
	 * changes it back: a place is written either as the free-text variant (tag {@code A1} wrapping one
	 * UTF8String) or as the structured sequence (tag {@code 30} with {@code AA}/{@code AB}/{@code AC} as
	 * UTF8String and {@code AD}/{@code AE} as PrintableString). For an address that splits back into its
	 * five parts the round trip is lossless. The test uses the address of {@code ProfileNPA01}, whose region
	 * is absent.
	 */
	@Test
	public void testTheFreeTextCheckboxDecidesTheEncoding() {
		load(STRUCTURED_ADDRESS);
		byte[] asLoaded = panel.getContent();

		tickFreeText();

		assertEquals("the place has to be written as free text now", FREE_TEXT_ADDRESS,
				HexString.encode(panel.getContent()));
		assertEquals("the free text is the five parts, separated", "HEIDESTRAẞE 17, KÖLN, , D, 51147",
				freeTextValue());

		untickFreeText();

		assertEquals("unticking has to restore the structured encoding byte for byte",
				HexString.encode(asLoaded), HexString.encode(panel.getContent()));
	}

	/**
	 * The parts are separated by {@code ", "} - the one form the application uses everywhere for a place
	 * in a single field, the read-only line of the Retrieved Data view included.
	 */
	@Test
	public void testTheSeparatorBetweenTheParts() {
		load(STRUCTURED_ADDRESS);

		tickFreeText();

		assertTrue("the parts must be separated by a comma and a blank: " + freeTextValue(),
				freeTextValue().contains("KÖLN, , D"));
	}

	/**
	 * What the panel writes for a place whose five parts are all present and empty ({@code ProfileSP07}):
	 * it shows the place as an empty free text, so writing it back yields the free-text variant with an
	 * empty value, which is a different encoding from the one the profile ships. It only reaches the card
	 * when the panel is actually dirty. Loading alone is not a change, as the next test checks.
	 */
	@Test
	public void testAnEmptyPlaceIsWrittenBackAsAnEmptyFreeText() {
		load(EMPTY_DATA_GROUP);

		assertTrue("free text has to be ticked", isFreeText());
		assertEquals("7104A1020C00", HexString.encode(panel.getContent()));
	}

	/** A loaded address is not a change, so the section must not report itself dirty. */
	@Test
	public void testLoadingIsNotAChange() {
		load(FREE_TEXT);

		assertFalse("a freshly loaded address counts as changed", panel.isDirty());
	}

	/**
	 * Unticking "Free Text Place" with a text that does not split into the five fields opens the
	 * "Mapping not possible" dialog; "Use old values" has to keep exactly that free text.
	 */
	@Test
	public void testUseOldValuesKeepsTheFreeText() {
		load(FREE_TEXT);
		answerDialog("Use old values");

		untickFreeText();

		assertTrue("the panel has to stay in free-text mode", isFreeText());
		assertEquals("the old free text was lost", "Some place X?", freeTextValue());
	}

	/** "Discard values" is the other way out: the fields are cleared and free text is off. */
	@Test
	public void testDiscardValuesClearsTheFields() {
		load(FREE_TEXT);
		answerDialog("Discard values");

		untickFreeText();

		assertFalse("free text should be off now", isFreeText());
		assertTrue("the fields should be empty: " + fieldValues(), fieldValues().isBlank());
	}

	private void load(String contentAsHex) {
		panel.load(HexString.toByteArray(contentAsHex.replace(" ", "")));
		pump();
	}

	/** Ticks the free-text checkbox as a click would. */
	private void tickFreeText() {
		Button freeText = checkbox("Free Text Place");
		freeText.setSelection(true);
		freeText.notifyListeners(SWT.Selection, new Event());
		pump();
	}

	/** Unticks the free-text checkbox as a click would, dialog included. */
	private void untickFreeText() {
		Button freeText = checkbox("Free Text Place");
		freeText.setSelection(false);
		freeText.notifyListeners(SWT.Selection, new Event());
		pump();
	}

	/**
	 * Presses the given button of the next dialog that opens. A modal dialog runs its own event loop, so
	 * the answer has to be scheduled before the dialog is triggered.
	 *
	 * @param label the button to press
	 */
	private void answerDialog(String label) {
		display.timerExec(200, new Runnable() {
			@Override
			public void run() {
				for (Shell candidate : display.getShells()) {
					if (candidate == shell || candidate.isDisposed() || !candidate.isVisible()) {
						continue;
					}
					for (Control control : controls(candidate)) {
						if (control instanceof Button button && label.equals(button.getText().replace("&", ""))) {
							button.notifyListeners(SWT.Selection, new Event());
							return;
						}
					}
				}
				if (!display.isDisposed()) {
					display.timerExec(200, this);
				}
			}
		});
	}

	/** @return whether the "Free Text Place" variant is selected */
	private boolean isFreeText() {
		return checkbox("Free Text Place").getSelection();
	}

	/** @return the content of the free-text field */
	private String freeTextValue() {
		List<Text> fields = textFields();
		return fields.get(fields.size() - 1).getText();
	}

	/** @return the contents of the structured fields, joined for readable assertions */
	private String fieldValues() {
		List<String> values = new ArrayList<>();
		List<Text> fields = textFields();
		for (int i = 0; i < fields.size() - 1; i++) {
			values.add(fields.get(i).getText());
		}
		return String.join(" ", values).trim();
	}

	/** @return the panel's text fields: street, city, region, country, ZIP and the free text */
	private List<Text> textFields() {
		List<Text> fields = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof Text text) {
				fields.add(text);
			}
		}
		return fields;
	}

	private Button checkbox(String label) {
		for (Control control : controls(panel)) {
			if (control instanceof Button button && (button.getStyle() & SWT.CHECK) != 0
					&& button.getText().trim().startsWith(label)) {
				return button;
			}
		}
		throw new IllegalStateException("no checkbox '" + label + "'");
	}

	/** @return every control below the given composite, depth first */
	private static List<Control> controls(Composite root) {
		List<Control> all = new ArrayList<>();
		collect(root, all);
		return all;
	}

	private static void collect(Composite parent, List<Control> all) {
		for (Control child : parent.getChildren()) {
			all.add(child);
			if (child instanceof Composite composite) {
				collect(composite, all);
			}
		}
	}
}
