package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

/**
 * Tests the dropdown behind the Document Type (DG1) and Nationality (DG10) fields: the value row that
 * doubles as the free-text field, the appearance as a plain text field outside edit mode, and the
 * popup's geometry, i.e. pixel details that no headless test can cover (a wrongly computed height leaves
 * an empty strip below the last row, an underestimated width cuts the entries off).
 * <p>
 * These are real SWT widgets, so the tests need a display. Without one they are skipped via
 * {@link Assume}, which keeps a headless build green.
 */
public class CodeSuggestionComboTest {

	/** Label of the row that switches the field to free-text entry, as the EIDPanel uses it. */
	private static final String FREE_TEXT_ROW = "<Free text>";
	/** Width the panel gives its value fields. */
	private static final int VALUE_WIDTH = 250;
	/** Rows the popup shows before it starts scrolling (see CodeSuggestionCombo). */
	private static final int MAX_VISIBLE_ROWS = 12;

	/** One display for the whole class: creating and disposing one per test upsets GTK. */
	private static Display display;

	private Shell shell;
	private CodeSuggestionCombo combo;

	@BeforeClass
	public static void requireDisplay() {
		try {
			display = new Display();
		} catch (SWTError | UnsatisfiedLinkError e) {
			Assume.assumeNoException("SWT needs a display, skipping the UI tests", e);
		}
	}

	@AfterClass
	public static void disposeDisplay() {
		if (display != null && !display.isDisposed()) {
			display.dispose();
		}
		display = null;
	}

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		combo = createCombo(docTypeItems());
		shell.setSize(400, 200);
		shell.open();
		pump();
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump(); // let the disposal (and any popup closing with it) run
	}

	/** Outside edit mode the widget has to look like any other read-only value field. */
	@Test
	public void testViewModeLooksLikeAPlainTextField() {
		combo.setEditable(false);
		combo.setPickerVisible(false);
		pump();

		assertFalse("the row must not be typeable", combo.getTextControl().getEditable());
		assertFalse("the drop-down button must be hidden", arrowButton().isVisible());
		assertTrue("the text field must use the full width",
				combo.getTextControl().getSize().x >= combo.getSize().x - 2);
	}

	/** In edit mode the row is typeable and the list can be opened again. */
	@Test
	public void testEditModeShowsTheDropdown() {
		combo.setEditable(false);
		combo.setPickerVisible(false);
		pump();
		int textWidthViewMode = combo.getTextControl().getSize().x;

		combo.setEditable(true);
		combo.setPickerVisible(true);
		pump();

		assertTrue("the row must be typeable", combo.getTextControl().getEditable());
		assertTrue("the drop-down button must be visible", arrowButton().isVisible());
		assertTrue("the text field gives way to the button",
				combo.getTextControl().getSize().x < textWidthViewMode);
	}

	/** The free-text row is shown by its label alone, the others as "code - description". */
	@Test
	public void testRowLabels() {
		Table table = openPopup();

		assertEquals(docTypeItems().size(), table.getItemCount());
		assertEquals(FREE_TEXT_ROW, table.getItem(0).getText());
		assertTrue("a predefined row shows code and description",
				table.getItem(1).getText().startsWith("AR") && table.getItem(1).getText().contains("Residence"));
	}

	/** The popup ends with the last row: no empty strip below it, nothing clipped. */
	@Test
	public void testPopupHeightFitsTheRows() {
		Table table = openPopup();

		int contentBottom = table.getItem(table.getItemCount() - 1).getBounds().y + table.getItemHeight();
		int slack = table.getClientArea().height - contentBottom;
		assertTrue("the last row is clipped by " + -slack + "px", slack >= 0);
		assertTrue("an empty strip of " + slack + "px is left below the last row", slack <= 2);
	}

	/** The list is at least as wide as the field it belongs to, and wider if a row needs it. */
	@Test
	public void testPopupWidth() {
		Table table = openPopup();
		Shell popup = table.getShell();

		assertTrue("the list is narrower than the field", popup.getSize().x >= combo.getSize().x);
		for (int i = 0; i < table.getItemCount(); i++) {
			assertTrue("row " + i + " is cut off",
					table.getItem(i).getBounds().width <= table.getClientArea().width);
		}
	}

	/** Picking a predefined entry puts its code into the value row and closes the list. */
	@Test
	public void testPickingAPredefinedEntry() {
		Table table = openPopup();

		choose(table, 3); // "ID  -  nPA"

		assertEquals("ID", combo.getSelectedCode());
		assertEquals("the popup has to close", 1, display.getShells().length);
	}

	/** Picking the free-text row clears the value, so the user can type their own. */
	@Test
	public void testPickingTheFreeTextRow() {
		Table table = openPopup();
		choose(table, 3);
		table = openPopup();

		choose(table, 0);

		assertTrue("the value has to be cleared", combo.getSelectedCode().isEmpty());
	}

	/** Whatever is typed into the row is the value. The panel writes it back. */
	@Test
	public void testTypedFreeTextIsTheValue() {
		combo.setEditable(true);

		combo.getTextControl().setText("XYZ");
		pump();

		assertEquals("XYZ", combo.getSelectedCode());
	}

	/** More entries than fit are scrollable, and the popup does not grow beyond its row limit. */
	@Test
	public void testLongListScrolls() {
		List<String[]> many = new ArrayList<>();
		many.add(new String[] { "", FREE_TEXT_ROW });
		for (int i = 1; i <= 25; i++) {
			many.add(new String[] { "C" + i, "Country number " + i });
		}
		combo = createCombo(many);
		shell.layout(true, true);
		pump();

		Table table = openPopup();

		assertEquals(many.size(), table.getItemCount());
		int visibleRows = table.getClientArea().height / table.getItemHeight();
		assertTrue("more than " + MAX_VISIBLE_ROWS + " rows are shown: " + visibleRows,
				visibleRows <= MAX_VISIBLE_ROWS);
	}

	/** @return the document types as the EIDPanel offers them: the free-text row plus the codes */
	private static List<String[]> docTypeItems() {
		List<String[]> items = new ArrayList<>();
		items.add(new String[] { "", FREE_TEXT_ROW });
		items.add(new String[] { "AR", "Residence Permit" });
		items.add(new String[] { "AS", "Residence Permit" });
		items.add(new String[] { "ID", "nPA" });
		items.add(new String[] { "UB", "eID card for union citizens" });
		items.add(new String[] { "OU", "Smart eID" });
		return items;
	}

	private CodeSuggestionCombo createCombo(List<String[]> items) {
		CodeSuggestionCombo created = new CodeSuggestionCombo(shell);
		List<String> codes = new ArrayList<>();
		List<String> descriptions = new ArrayList<>();
		for (String[] item : items) {
			codes.add(item[0]);
			descriptions.add(item[1]);
		}
		created.setItems(codes, descriptions);
		GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
		data.widthHint = VALUE_WIDTH;
		created.setLayoutData(data);
		created.setEditable(true);
		created.setPickerVisible(true);
		return created;
	}

	/** @return the drop-down button of the combo under test */
	private Button arrowButton() {
		for (Control child : combo.getChildren()) {
			if (child instanceof Button button) {
				return button;
			}
		}
		throw new IllegalStateException("the combo has no drop-down button");
	}

	/** Opens the list as a click on the button would and returns its table. */
	private Table openPopup() {
		arrowButton().notifyListeners(SWT.Selection, new Event());
		pump();
		for (Shell candidate : display.getShells()) {
			for (Control child : candidate.getChildren()) {
				if (child instanceof Table table) {
					return table;
				}
			}
		}
		throw new IllegalStateException("the list did not open");
	}

	/** Picks a row as Enter on it would. */
	private void choose(Table table, int index) {
		table.setSelection(index);
		table.notifyListeners(SWT.DefaultSelection, new Event());
		pump();
	}

	private static void pump() {
		while (display.readAndDispatch()) {
			// let the widgets settle before measuring
		}
	}

}
