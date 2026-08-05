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
