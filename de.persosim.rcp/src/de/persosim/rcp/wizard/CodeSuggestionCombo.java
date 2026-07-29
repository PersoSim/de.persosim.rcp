package de.persosim.rcp.wizard;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

/**
 * A read-only dropdown offering code suggestions, each with a description. The dropdown list of an SWT
 * {@link org.eclipse.swt.widgets.Combo} is owned by the OS and cannot report hover events, so here the list
 * is a {@link Table} inside an own popup {@link Shell}, and every entry shows its description as a hover
 * tooltip while the dropdown is open. The entries are rendered as {@code code - description}. The popup is
 * sized to the longest row text (so it may be wider than the widget itself, but never wider than needed).
 * <p>
 * The widget shows only the selected code. Picking an entry notifies the
 * {@link #setSelectionListener(Consumer) selection listener} with that code.
 */
public class CodeSuggestionCombo extends Composite {

	/** Separator between code and description in a dropdown row. */
	private static final String LABEL_SEPARATOR = "  -  ";
	/** Maximum number of rows shown before the popup scrolls. */
	private static final int MAX_VISIBLE_ROWS = 12;
	/** Horizontal padding added to the widest row text (cell margins plus a safety margin). */
	private static final int ROW_TEXT_PADDING = 24;
	/** Width reserved for the vertical scrollbar once the rows exceed {@link #MAX_VISIBLE_ROWS}. */
	private static final int SCROLLBAR_ALLOWANCE = 18;
	/** Key under which a row keeps its code / description. */
	private static final String DATA_CODE = "code";
	private static final String DATA_DESCRIPTION = "description";

	private final Text codeText;
	private final Button arrowButton;

	private final List<String> codes = new ArrayList<>();
	private final List<String> descriptions = new ArrayList<>();

	private Shell popup;
	private Consumer<String> selectionListener;

	/**
	 * @param parent the parent composite
	 */
	public CodeSuggestionCombo(Composite parent) {
		super(parent, SWT.NONE);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout layout = new GridLayout(2, false);
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.horizontalSpacing = 0;
		setLayout(layout);

		codeText = new Text(this, SWT.BORDER | SWT.READ_ONLY | SWT.SINGLE);
		codeText.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		codeText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		codeText.addListener(SWT.MouseDown, e -> togglePopup());

		arrowButton = new Button(this, SWT.ARROW | SWT.DOWN);
		arrowButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		arrowButton.addListener(SWT.Selection, e -> togglePopup());

		addListener(SWT.Dispose, e -> closePopup());
	}

	/**
	 * Sets the selectable entries.
	 *
	 * @param codes        the codes written into the field when picked
	 * @param descriptions the descriptions shown in the row and as its hover tooltip (same size as
	 *                     {@code codes}, and entries may be {@code null}/empty)
	 */
	public void setItems(List<String> codes, List<String> descriptions) {
		this.codes.clear();
		this.descriptions.clear();
		if (codes != null) {
			this.codes.addAll(codes);
			for (int i = 0; i < codes.size(); i++) {
				String description = descriptions != null && i < descriptions.size() ? descriptions.get(i) : null;
				this.descriptions.add(description == null ? "" : description);
			}
		}
		closePopup(); // rebuilt on next open
	}

	/** @return the description registered for the given code, or {@code ""} if unknown. */
	public String getDescription(String code) {
		if (code != null) {
			for (int i = 0; i < codes.size(); i++) {
				if (codes.get(i).equalsIgnoreCase(code.trim())) {
					return descriptions.get(i);
				}
			}
		}
		return "";
	}

	/** Shows the given code (without notifying the selection listener). */
	public void setSelectedCode(String code) {
		codeText.setText(code == null ? "" : code);
	}

	/** @return the code currently shown. */
	public String getSelectedCode() {
		return codeText.getText();
	}

	/** Registers the callback invoked with the picked code. */
	public void setSelectionListener(Consumer<String> listener) {
		this.selectionListener = listener;
	}

	@Override
	public void setToolTipText(String toolTipText) {
		super.setToolTipText(toolTipText);
		codeText.setToolTipText(toolTipText);
		arrowButton.setToolTipText(toolTipText);
	}

	@Override
	public void setEnabled(boolean enabled) {
		super.setEnabled(enabled);
		codeText.setEnabled(enabled);
		arrowButton.setEnabled(enabled);
		if (!enabled) {
			closePopup();
		}
	}

	private void togglePopup() {
		if (popup != null && !popup.isDisposed()) {
			closePopup();
		} else if (isEnabled() && !codes.isEmpty()) {
			openPopup();
		}
	}

	/** Opens the dropdown popup: a table of "code - description" rows with per-row hover tooltips. */
	private void openPopup() {
		popup = new Shell(getShell(), SWT.ON_TOP | SWT.NO_TRIM);
		popup.setLayout(new FillLayout());

		Table table = new Table(popup, SWT.SINGLE | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.BORDER);
		table.setLinesVisible(false);
		table.setHeaderVisible(false);
		for (int i = 0; i < codes.size(); i++) {
			String code = codes.get(i);
			TableItem item = new TableItem(table, SWT.NONE);
			item.setText(rowLabel(i));
			item.setData(DATA_CODE, code);
			item.setData(DATA_DESCRIPTION, descriptions.get(i));
			if (code.equalsIgnoreCase(getSelectedCode().trim())) {
				table.setSelection(item);
			}
		}

		// Show the description of the hovered row as its tooltip.
		table.addListener(SWT.MouseMove, e -> {
			TableItem item = table.getItem(new Point(e.x, e.y));
			String tooltip = item == null ? null : (String) item.getData(DATA_DESCRIPTION);
			if (tooltip != null && tooltip.isEmpty()) {
				tooltip = null;
			}
			String current = table.getToolTipText();
			if (tooltip == null ? current != null : !tooltip.equals(current)) {
				table.setToolTipText(tooltip);
			}
		});
		table.addListener(SWT.MouseUp, e -> chooseRow(table.getItem(new Point(e.x, e.y))));
		table.addListener(SWT.DefaultSelection, e -> chooseRow(table.getSelectionCount() > 0 ? table.getSelection()[0] : null));
		table.addListener(SWT.KeyDown, e -> {
			if (e.character == SWT.ESC) {
				closePopup();
			} else if (e.character == SWT.CR || e.character == SWT.LF) {
				chooseRow(table.getSelectionCount() > 0 ? table.getSelection()[0] : null);
			}
		});
		popup.addListener(SWT.Deactivate, e -> closePopup());

		// Natural size of the fully populated table: includes the real font, the item indent and the
		// borders, which the text extent alone does not cover.
		Point preferred = table.computeSize(SWT.DEFAULT, SWT.DEFAULT);
		boolean scrolls = codes.size() > MAX_VISIBLE_ROWS;
		int width = computePopupWidth(table, preferred.x, scrolls);
		// Give short lists their natural height so no vertical scrollbar appears at all.
		int height = scrolls
				? MAX_VISIBLE_ROWS * table.getItemHeight() + 2 * table.getBorderWidth() + 4
				: preferred.y;
		Point location = toDisplay(0, getSize().y);
		// Keep the popup on screen if it would stick out to the right.
		int screenRight = getDisplay().getClientArea().x + getDisplay().getClientArea().width;
		int x = Math.min(location.x, screenRight - width);
		popup.setBounds(Math.max(getDisplay().getClientArea().x, x), location.y, width, height);
		popup.open();
		table.setFocus();
		if (table.getSelectionCount() > 0) {
			table.showSelection();
		}
	}

	/** @return the row label of the given entry: {@code code} alone, or {@code code - description}. */
	private String rowLabel(int index) {
		String code = codes.get(index);
		String description = descriptions.get(index);
		return description.isEmpty() ? code : code + LABEL_SEPARATOR + description;
	}

	/**
	 * @param preferredWidth the table's own preferred width (already includes font, indent, borders)
	 * @param scrolls        whether the rows exceed {@link #MAX_VISIBLE_ROWS} (so a scrollbar is shown)
	 * @return the popup width: just wide enough for the longest row text (plus cell padding and, while
	 *         the rows scroll, the scrollbar), but never narrower than the widget itself
	 */
	private int computePopupWidth(Table table, int preferredWidth, boolean scrolls) {
		int textWidth = 0;
		GC gc = new GC(table);
		try {
			gc.setFont(table.getFont());
			for (int i = 0; i < codes.size(); i++) {
				textWidth = Math.max(textWidth, gc.textExtent(rowLabel(i)).x);
			}
		} finally {
			gc.dispose();
		}
		int width = Math.max(textWidth + ROW_TEXT_PADDING + 2 * table.getBorderWidth(), preferredWidth);
		if (scrolls) {
			width += SCROLLBAR_ALLOWANCE;
		}
		return Math.max(width, getSize().x);
	}

	/** Applies the picked row (code into the field, listener notified) and closes the popup. */
	private void chooseRow(TableItem item) {
		if (item == null) {
			return;
		}
		String code = (String) item.getData(DATA_CODE);
		closePopup();
		setSelectedCode(code);
		if (selectionListener != null) {
			selectionListener.accept(code);
		}
	}

	private void closePopup() {
		if (popup != null && !popup.isDisposed()) {
			popup.dispose();
		}
		popup = null;
	}
}
