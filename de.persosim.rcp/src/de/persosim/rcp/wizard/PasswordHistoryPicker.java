package de.persosim.rcp.wizard;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

/**
 * Drop-down button offering recently entered passwords for the field next to it: it opens a popup
 * list of the stored values, and picking one is reported to the registered listener. It only holds the
 * button, so the password field itself stays a normal editable field (an SWT {@code Combo} would take
 * the highlighting and blinking of that field out of our hands).
 * <p>
 * With no stored value the button is disabled, so the list only appears when there is something to
 * choose from.
 */
public class PasswordHistoryPicker extends Composite {

	/** Rows shown before the list starts scrolling. */
	private static final int MAX_VISIBLE_ROWS = 8;
	/** Padding added to the widest row text so the value does not touch the border. */
	private static final int ROW_TEXT_PADDING = 28;
	/** Width reserved for the vertical scrollbar while the rows scroll. */
	private static final int SCROLLBAR_ALLOWANCE = 18;

	private final Button arrowButton;
	private final List<String> entries = new ArrayList<>();

	private Shell popup;
	private Consumer<String> selectionListener;
	/** Whether the caller wants the picker usable at all (combined with "are there entries?"). */
	private boolean allowed = true;

	/**
	 * @param parent the composite holding the button, e.g. the row of the password field
	 */
	public PasswordHistoryPicker(Composite parent) {
		super(parent, SWT.NONE);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		setLayout(new FillLayout());

		arrowButton = new Button(this, SWT.ARROW | SWT.DOWN);
		arrowButton.setToolTipText("Show the last entered passwords of the requested type.");
		arrowButton.addListener(SWT.Selection, e -> togglePopup());

		addListener(SWT.Dispose, e -> closePopup());
		updateEnablement();
	}

	/**
	 * Replaces the offered values.
	 *
	 * @param values the stored passwords, most recent first
	 */
	public void setItems(List<String> values) {
		entries.clear();
		if (values != null) {
			entries.addAll(values);
		}
		closePopup();
		updateEnablement();
	}

	/**
	 * @param listener notified with the picked value
	 */
	public void setSelectionListener(Consumer<String> listener) {
		this.selectionListener = listener;
	}

	@Override
	public void setEnabled(boolean enabled) {
		allowed = enabled;
		super.setEnabled(enabled);
		updateEnablement();
	}

	private void updateEnablement() {
		if (arrowButton != null && !arrowButton.isDisposed()) {
			arrowButton.setEnabled(allowed && !entries.isEmpty());
		}
	}

	private void togglePopup() {
		if (popup != null && !popup.isDisposed()) {
			closePopup();
		} else if (allowed && !entries.isEmpty()) {
			openPopup();
		}
	}

	private void openPopup() {
		popup = new Shell(getShell(), SWT.ON_TOP | SWT.NO_TRIM);
		popup.setLayout(new FillLayout());

		Table table = new Table(popup, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.BORDER);
		table.setLinesVisible(false);
		table.setHeaderVisible(false);
		// The popup is an own shell and does not inherit the font applied to the page, so set it
		// explicitly. Otherwise the rows are drawn in a different font than the one used for sizing below.
		table.setFont(getFont());
		// One column, packed after filling: this sizes a table to its content reliably.
		TableColumn column = new TableColumn(table, SWT.LEFT);
		for (String entry : entries) {
			new TableItem(table, SWT.NONE).setText(entry);
		}
		column.pack();
		table.setSelection(0);

		table.addListener(SWT.MouseUp, e -> choose(table.getItem(new Point(e.x, e.y))));
		table.addListener(SWT.DefaultSelection,
				e -> choose(table.getSelectionCount() > 0 ? table.getSelection()[0] : null));
		table.addListener(SWT.KeyDown, e -> {
			if (e.character == SWT.ESC) {
				closePopup();
			} else if (e.character == SWT.CR || e.character == SWT.LF) {
				choose(table.getSelectionCount() > 0 ? table.getSelection()[0] : null);
			}
		});
		popup.addListener(SWT.Deactivate, e -> closePopup());

		// The width of the longest entry decides: the column is set to it explicitly (pack() can come out a
		// few pixels short), and the shell adds borders plus the vertical scrollbar, which claims client
		// width even while it is not visible and would otherwise cut the entries off ("50054...").
		int columnWidth = Math.max(column.getWidth(), measureWidestEntry(table) + ROW_TEXT_PADDING);
		column.setWidth(columnWidth);
		boolean scrolls = entries.size() > MAX_VISIBLE_ROWS;
		int width = columnWidth + 2 * table.getBorderWidth() + SCROLLBAR_ALLOWANCE;
		// Height for exactly the rows shown (computeTrim knows the table's borders/insets), so there is no
		// empty strip below the last entry.
		int visibleRows = scrolls ? MAX_VISIBLE_ROWS : entries.size();
		int height = table.computeTrim(0, 0, columnWidth, visibleRows * table.getItemHeight()).height;
		// Below the button, aligned to its right edge, and kept on screen.
		Point location = toDisplay(getSize().x - width, getSize().y);
		int screenLeft = getDisplay().getClientArea().x;
		int screenRight = screenLeft + getDisplay().getClientArea().width;
		int x = Math.max(screenLeft, Math.min(location.x, screenRight - width));
		popup.setBounds(x, location.y, width, height);
		// The popup is a shell of its own, so the stylesheet has to be applied to it as well.
		ThemeApplier.apply(popup);
		popup.open();
		// Now that the table has its real client area, let the column use all of it: no entry can be
		// clipped, and the selection highlight spans the full row.
		column.setWidth(Math.max(columnWidth, table.getClientArea().width));
		fitPopupHeight(table, visibleRows);
		table.setFocus();
	}

	/**
	 * Trims the opened popup to the rows it shows: a height computed before opening is an estimate (item
	 * height, borders and insets are exact only once the table is realized), and a surplus shows up as an
	 * empty strip below the last row.
	 *
	 * @param table       the popup's table
	 * @param visibleRows the number of rows the popup is meant to show
	 */
	private void fitPopupHeight(Table table, int visibleRows) {
		if (table.getItemCount() == 0) {
			return;
		}
		table.setTopIndex(0); // measure from the first row, so nothing is scrolled out of view
		int lastRow = Math.min(visibleRows, table.getItemCount()) - 1;
		int contentHeight = table.getItem(lastRow).getBounds().y + table.getItemHeight();
		// The frame's real height: computeTrim over-reserves on GTK (6px in a WSLg run), which would leave
		// exactly the empty strip below the last row that this correction is about.
		int frameHeight = popup.getSize().y - table.getClientArea().height;
		int height = contentHeight + frameHeight;
		if (height > 0 && height != popup.getSize().y) {
			popup.setSize(popup.getSize().x, height);
		}
	}

	/**
	 * @param table the popup's table, whose font is the one its rows are drawn in
	 * @return the width of the longest entry's text
	 */
	private int measureWidestEntry(Table table) {
		int textWidth = 0;
		GC gc = new GC(table);
		try {
			gc.setFont(table.getFont());
			for (String entry : entries) {
				textWidth = Math.max(textWidth, gc.textExtent(entry).x);
			}
		} finally {
			gc.dispose();
		}
		return textWidth;
	}

	private void choose(TableItem item) {
		if (item == null) {
			return;
		}
		String value = item.getText();
		closePopup();
		if (selectionListener != null) {
			selectionListener.accept(value);
		}
	}

	private void closePopup() {
		if (popup != null && !popup.isDisposed()) {
			popup.dispose();
		}
		popup = null;
	}
}
