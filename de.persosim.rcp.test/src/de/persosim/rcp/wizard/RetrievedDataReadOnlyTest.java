package de.persosim.rcp.wizard;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.ProviderBc;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.rcp.test.SwtTestSupport;
import de.persosim.simulator.perso.ProfileNPA01;

/**
 * Tests that the Retrieved Data of the Simulation page is read-only: it shows the profile the
 * simulation runs with, and nothing there may be changed. The same class serves the Profile Selection page,
 * where everything is editable from the start, so each rule is asserted against both instances, with the
 * editable one as the negative control.
 */
public class RetrievedDataReadOnlyTest extends SwtTestSupport {

	private Shell shell;

	@BeforeClass
	public static void setUpCrypto() {
		// Building a personalization reconstructs its key pairs, which needs a crypto provider.
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** Not one value field of the Simulation page's panel accepts typing. */
	@Test
	public void testNoFieldOfTheSimulationPanelIsEditable() {
		RetrievedDataPanel panel = panel(false);

		List<String> editable = new ArrayList<>();
		for (Text field : textFields(panel)) {
			if (field.getEditable()) {
				editable.add(field.getText());
			}
		}

		assertTrue("these fields can be edited on the Simulation page: " + editable, editable.isEmpty());
	}

	/** The Profile Selection panel is the counter-example: there the fields are editable from the start. */
	@Test
	public void testTheProfileSelectionPanelStaysEditable() {
		RetrievedDataPanel panel = panel(true);

		boolean anyEditable = false;
		for (Text field : textFields(panel)) {
			anyEditable |= field.getEditable();
		}

		assertTrue("no field of the editable panel accepts typing", anyEditable);
	}

	/**
	 * A field that cannot be edited has the read-only surface and an editable one does not, so "shown, not
	 * editable" is visible.
	 */
	@Test
	public void testAFieldThatCannotBeEditedIsGreyedOut() {
		RetrievedDataPanel readOnly = panel(false);
		List<Text> fields = textFields(readOnly);
		assertFalse("no value field was found at all", fields.isEmpty());

		for (Text field : fields) {
			assertEquals("a read-only field does not carry the read-only surface: '" + field.getText() + "'",
					ThemeColors.color(display, ThemeColors.Key.FIELD_READ_ONLY), field.getBackground());
		}
		assertNotEquals("the read-only surface cannot be told from an editable field's",
				ThemeColors.color(display, ThemeColors.Key.FIELD_READ_ONLY),
				ThemeColors.color(display, ThemeColors.Key.STATE_NORMAL));
	}

	/** The drop-down of DG1/DG10 is not even offered while the panel only shows its values. */
	@Test
	public void testTheDropDownIsNotOfferedOnTheSimulationPage() {
		RetrievedDataPanel panel = panel(false);

		List<CodeSuggestionCombo> combos = combos(panel);
		assertFalse("the panel has no code drop-down at all", combos.isEmpty());
		for (CodeSuggestionCombo combo : combos) {
			Button arrow = arrowOf(combo);
			assertNotNull("the drop-down has no arrow button", arrow);
			assertFalse("the drop-down arrow is still shown", arrow.getVisible());
			assertFalse("the drop-down row can be typed in", combo.getTextControl().getEditable());
		}
	}

	/**
	 * Clicking such a row must not open the list either. On the editable instance a read-only row is a
	 * picker, so the click that opens it there has to be refused here. Otherwise an entry could be picked
	 * and the value would change on a page that only shows it.
	 */
	@Test
	public void testClickingTheRowDoesNotOpenTheList() {
		RetrievedDataPanel panel = panel(false);
		int shellsBefore = display.getShells().length;

		for (CodeSuggestionCombo combo : combos(panel)) {
			combo.getTextControl().notifyListeners(SWT.MouseDown, new Event());
			pump();
			Button arrow = arrowOf(combo);
			if (arrow != null) {
				arrow.notifyListeners(SWT.Selection, new Event());
				pump();
			}
		}

		assertEquals("a drop-down list was opened", shellsBefore, display.getShells().length);
		assertFalse("the panel reports a change although nothing can be changed", panel.isDirty());
	}

	/** On the editable instance the same click does open the list (negative control). */
	@Test
	public void testTheEditablePanelStillOpensItsList() {
		RetrievedDataPanel panel = panel(true);
		List<CodeSuggestionCombo> combos = combos(panel);
		assertFalse("the panel has no code drop-down at all", combos.isEmpty());
		CodeSuggestionCombo combo = combos.get(0);
		Button arrow = arrowOf(combo);
		assertNotNull("the drop-down has no arrow button", arrow);
		assertTrue("the drop-down arrow is not shown on the editable panel", arrow.getVisible());
		int shellsBefore = display.getShells().length;

		arrow.notifyListeners(SWT.Selection, new Event());
		pump();

		assertEquals("the editable panel did not open its list", shellsBefore + 1, display.getShells().length);
	}

	/** Builds a panel of the given flavour, filled with a profile, in its own shell. */
	/**
	 * Without a profile (none selected yet, or "Profile from file" cancelled) the Profile Selection instance
	 * accepts no input either: no field is editable and "Expert Mode" is greyed out. With a profile it is
	 * editable, and when the profile goes away it is read-only again.
	 */
	@Test
	public void testNothingCanBeEnteredWithoutAProfile() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		RetrievedDataPanel panel = new RetrievedDataPanel(shell, true);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(1200, 800);
		shell.open();
		pump();

		assertTrue("fields are editable without a profile: " + editableFields(panel), editableFields(panel).isEmpty());
		assertFalse("Expert Mode can be switched without a profile", button(panel, "Expert Mode").isEnabled());

		panel.update(new ProfileNPA01());
		pump();
		assertFalse("the loaded profile cannot be edited", editableFields(panel).isEmpty());
		assertTrue("Expert Mode is not available with a profile", button(panel, "Expert Mode").isEnabled());

		panel.update(null);
		pump();
		assertTrue("fields stay editable after the profile went away: " + editableFields(panel),
				editableFields(panel).isEmpty());
		assertFalse("Expert Mode stays available after the profile went away",
				button(panel, "Expert Mode").isEnabled());
	}

	/**
	 * @return the text of every field below the panel that accepts typing: editable, enabled and shown. A field
	 *         that is disabled (the DS certificate and key paths of the Signature Settings without a profile) or
	 *         not shown takes no input either, although its own editable flag is set.
	 */
	private static List<String> editableFields(Composite panel) {
		List<String> editable = new ArrayList<>();
		for (Text field : textFields(panel)) {
			if (field.getEditable() && field.isEnabled() && field.isVisible()) {
				editable.add(field.getText());
			}
		}
		return editable;
	}

	/** @return the button below the panel that carries the text */
	private static Button button(Composite panel, String text) {
		for (Control control : controls(panel)) {
			if (control instanceof Button button && text.equals(button.getText())) {
				return button;
			}
		}
		throw new AssertionError("no button '" + text + "'");
	}

	private RetrievedDataPanel panel(boolean editable) {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		RetrievedDataPanel panel = new RetrievedDataPanel(shell, editable);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(1200, 800);
		shell.open();
		panel.update(new ProfileNPA01());
		pump();
		return panel;
	}

	/** @return every text field below the panel that shows a value (an empty one included) */
	private static List<Text> textFields(Composite panel) {
		List<Text> fields = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof Text text && !text.isDisposed()) {
				fields.add(text);
			}
		}
		return fields;
	}

	private static List<CodeSuggestionCombo> combos(Composite panel) {
		List<CodeSuggestionCombo> combos = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof CodeSuggestionCombo combo && !combo.isDisposed()) {
				combos.add(combo);
			}
		}
		return combos;
	}

	/** The drop-down button of a combo, addressed by its style because the widget does not expose it. */
	private static Button arrowOf(CodeSuggestionCombo combo) {
		for (Control child : combo.getChildren()) {
			if (child instanceof Button button && (button.getStyle() & SWT.ARROW) != 0) {
				return button;
			}
		}
		return null;
	}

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
