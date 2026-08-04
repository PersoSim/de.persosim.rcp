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
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;


/**
 * Tests the drop-down offering the last entered PIN/CAN/PUK values next to the Simulation page's
 * password field: when it can be used at all, what it lists, that picking a value is reported, and that
 * the popup shows every entry in full, without an ellipsis.
 */
public class PasswordHistoryPickerTest extends SwtTestSupport {

	/** Rows the popup shows before it starts scrolling (see PasswordHistoryPicker). */
	private static final int MAX_VISIBLE_ROWS = 8;

	private Shell shell;
	private PasswordHistoryPicker picker;
	/** The value the picker reported last, as the panel would receive it. */
	private String picked;

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		picker = new PasswordHistoryPicker(shell);
		picker.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
		picker.setSelectionListener(value -> picked = value);
		picked = null;
		shell.setSize(300, 120);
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

	/** Without stored values there is nothing to choose from, so the button stays disabled. */
	@Test
	public void testDisabledWithoutEntries() {
		picker.setItems(List.of());
		pump();

		assertFalse("the button must be disabled without entries", arrowButton().isEnabled());
	}

	/** With values the button becomes usable again. */
	@Test
	public void testEnabledWithEntries() {
		picker.setItems(List.of("123456"));
		pump();

		assertTrue("the button must be enabled with entries", arrowButton().isEnabled());
	}

	/** A caller can switch the picker off regardless of its entries. */
	@Test
	public void testDisabledByCaller() {
		picker.setItems(List.of("123456"));
		picker.setEnabled(false);
		pump();

		assertFalse("the caller's setEnabled(false) wins", arrowButton().isEnabled());
	}

	/** The list shows the values in the given order, most recent first, as the history returns them. */
	@Test
	public void testListsTheValuesInOrder() {
		picker.setItems(List.of("333333", "222222", "111111"));
		pump();

		Table table = openPopup();

		assertEquals(3, table.getItemCount());
		assertEquals("333333", table.getItem(0).getText());
		assertEquals("111111", table.getItem(2).getText());
	}

	/** Every entry has to be fully visible. A column a few pixels too narrow cuts it off. */
	@Test
	public void testEntriesAreNotCutOff() {
		picker.setItems(List.of("9876543210", "5005404444", "500540"));
		pump();

		Table table = openPopup();

		for (int i = 0; i < table.getItemCount(); i++) {
			assertTrue("entry " + i + " is cut off",
					table.getItem(i).getBounds().width <= table.getClientArea().width);
		}
	}

	/** The popup ends with its last row: no empty strip below it, nothing clipped. */
	@Test
	public void testPopupHeightFitsTheRows() {
		picker.setItems(List.of("111111", "222222", "333333"));
		pump();

		Table table = openPopup();

		int contentBottom = table.getItem(table.getItemCount() - 1).getBounds().y + table.getItemHeight();
		int slack = table.getClientArea().height - contentBottom;
		assertTrue("the last row is clipped by " + -slack + "px", slack >= 0);
		assertTrue("an empty strip of " + slack + "px is left below the last row", slack <= 2);
	}

	/** Picking a value reports it, so the panel can put it into the password field. */
	@Test
	public void testPickingAValueIsReported() {
		picker.setItems(List.of("111111", "222222"));
		pump();
		Table table = openPopup();

		table.setSelection(1);
		table.notifyListeners(SWT.DefaultSelection, new Event());
		pump();

		assertEquals("222222", picked);
		assertEquals("the popup has to close", 1, display.getShells().length);
	}

	/** More entries than fit are scrolled. The popup does not grow beyond its row limit. */
	@Test
	public void testLongListScrolls() {
		List<String> many = new ArrayList<>();
		for (int i = 0; i < MAX_VISIBLE_ROWS + 4; i++) {
			many.add(String.format("10000%d", i));
		}
		picker.setItems(many);
		pump();

		Table table = openPopup();

		assertEquals(many.size(), table.getItemCount());
		int visibleRows = table.getClientArea().height / table.getItemHeight();
		assertTrue("more than " + MAX_VISIBLE_ROWS + " rows are shown: " + visibleRows,
				visibleRows <= MAX_VISIBLE_ROWS);
	}

	/** @return the picker's drop-down button */
	private Button arrowButton() {
		for (Control child : picker.getChildren()) {
			if (child instanceof Button button) {
				return button;
			}
		}
		throw new IllegalStateException("the picker has no drop-down button");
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
}
