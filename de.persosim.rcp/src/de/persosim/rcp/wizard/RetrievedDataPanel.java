package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;
import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.HexString;

/**
 * Reusable "Retrieved Data" widget showing the data groups read from a
 * personalization profile. Used on both the Profile Selection and Simulation
 * pages so the two look identical and can be placed at the same position
 * (avoiding visual jumps when switching pages).
 * <p>
 * The "Retrieved Data" title stays fixed at the top (it never scrolls) and holds
 * an "Edit" button on the right. Toggling it makes all value fields editable and
 * lighter. Only the fields below the title scroll (via the panel-level scrollbar,
 * shown only when needed). Each value wraps at its width and always shows at least
 * {@link #MIN_VISIBLE_LINES} lines, growing to fit longer content.
 */
public class RetrievedDataPanel extends Composite {

	/** Width of a single value block. */
	private static final int VALUE_WIDTH = 140;
	/** Width of a whole field block (header + value). */
	private static final int FIELD_WIDTH = 180;
	/** Minimum number of text lines a value field always shows. */
	private static final int MIN_VISIBLE_LINES = 3;

	/** Field label texts paired with the data-group FID they read from. */
	private static final String[][] FIELDS = {
			{ "Family Name [DG5]", OrderedFileList.FID_DG5 },
			{ "Birth Name [DG13]", OrderedFileList.FID_DG13 },
			{ "Given Name(s) [DG4]", OrderedFileList.FID_DG4 },
			{ "Doctoral Degree [DG7]", OrderedFileList.FID_DG7 },
			{ "Date of Birth [DG8]", OrderedFileList.FID_DG8 },
			{ "Place of Birth [DG9]", OrderedFileList.FID_DG9 },
			{ "Address [DG17]", OrderedFileList.FID_DG17 },
			{ "Document Type [DG1]", OrderedFileList.FID_DG1 },
			{ "Nationality [DG10]", OrderedFileList.FID_DG10 },
			{ "Religious/\nArtistic Name [DG6]", OrderedFileList.FID_DG6 },
			{ "Issuing Country [DG2]", OrderedFileList.FID_DG2 },
			{ "Valid until [DG3]", OrderedFileList.FID_DG3 },
			{ "Municipality ID [DG18]", OrderedFileList.FID_DG18 } };

	/** Marker appended to a header when its value has been changed while editing. */
	private static final String CHANGED_MARKER = " *";

	private final Text[] valueFields = new Text[FIELDS.length];
	private final Label[] fieldHeaders = new Label[FIELDS.length];
	/** The last loaded (profile) value per field, used to detect edits. */
	private final String[] originalValues = new String[FIELDS.length];

	private final ScrolledComposite scroll;
	private final Composite content;
	private Label header;
	private Button editButton;
	private boolean editing;
	/** Set while values are updated programmatically to suppress the grow-on-edit listener. */
	private boolean updating;
	/** Global edit status: {@code true} once at least one value has been changed. */
	private boolean dirty;
	/** Profile file name shown in the header while editing. */
	private String profileName = "";
	/** Notified with the new edit state whenever edit mode is toggled. */
	private Consumer<Boolean> editListener;

	/**
	 * @param parent         the parent composite
	 * @param showEditButton whether the header shows an "Edit" button (making the
	 *                       fields editable). When {@code false} the panel is
	 *                       view-only.
	 */
	public RetrievedDataPanel(Composite parent, boolean showEditButton) {
		super(parent, SWT.BORDER);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout panelLayout = new GridLayout(1, false);
		panelLayout.marginWidth = 0;
		panelLayout.marginHeight = 0;
		panelLayout.verticalSpacing = 0;
		setLayout(panelLayout);

		createHeaderBar(this, showEditButton);

		scroll = new ScrolledComposite(this, SWT.H_SCROLL | SWT.V_SCROLL);
		scroll.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		scroll.setExpandHorizontal(true);
		scroll.setExpandVertical(true);

		content = new Composite(scroll, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout layout = new GridLayout(3, true);
		// Minimal spacing so more fits before scrollbars are needed.
		layout.horizontalSpacing = 8;
		layout.verticalSpacing = 6;
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		content.setLayout(layout);

		for (int i = 0; i < FIELDS.length; i++) {
			createFieldBlock(content, FIELDS[i][0], i);
		}

		scroll.setContent(content);
		scroll.addListener(SWT.Resize, e -> refreshScrollMinSize());
		// Initialise the empty state, the field heights and the read-only styling.
		clear();
		setEditing(false);
	}

	/** Fixed title row with the "Retrieved Data" label and (optionally) the "Edit" button. */
	private void createHeaderBar(Composite parent, boolean showEditButton) {
		Composite headerBar = new Composite(parent, SWT.NONE);
		headerBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		headerBar.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout headerLayout = new GridLayout(showEditButton ? 2 : 1, false);
		headerLayout.marginWidth = 6;
		headerLayout.marginHeight = 6;
		headerBar.setLayout(headerLayout);

		header = new Label(headerBar, SWT.NONE);
		header.setText("Retrieved Data");
		header.setToolTipText("Displayed data read from the selected personalization profile");
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");
		header.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		if (showEditButton) {
			editButton = new Button(headerBar, SWT.PUSH);
			editButton.setText("Edit");
			editButton.setToolTipText("Make the fields editable");
			editButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
			editButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> setEditing(!editing)));
		}
	}

	private void createFieldBlock(Composite parent, String labelText, int index) {
		Composite fieldComposite = new Composite(parent, SWT.NONE);
		GridData fieldData = new GridData(SWT.FILL, SWT.TOP, true, false);
		fieldData.widthHint = FIELD_WIDTH;
		fieldComposite.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 0;
		fieldLayout.marginHeight = 0;
		fieldLayout.verticalSpacing = 3;
		fieldComposite.setLayout(fieldLayout);

		Label lbl = new Label(fieldComposite, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
		lbl.setToolTipText(labelText);
		fieldHeaders[index] = lbl;

		// Multi-line, wrapping value sized to its content (at least MIN_VISIBLE_LINES
		// lines). No own scrollbar. The panel scrolls when the fields don't all fit.
		// Read-only until the Edit button is pressed.
		Text value = new Text(fieldComposite, SWT.MULTI | SWT.WRAP);
		value.setEditable(false);
		value.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData valueData = new GridData(SWT.FILL, SWT.TOP, true, false);
		valueData.widthHint = VALUE_WIDTH;
		value.setLayoutData(valueData);
		// While editing, let the field grow with the typed text and mark changes.
		value.addModifyListener(e -> {
			if (!updating) {
				applyFieldHeight(index);
				markChanged(index);
				content.layout(true, true);
				refreshScrollMinSize();
			}
		});

		valueFields[index] = value;
	}

	/**
	 * Fills the fields with the data groups read from the given personalization.
	 * A {@code null} personalization clears all fields.
	 *
	 * @param perso the personalization to display, or {@code null}
	 */
	public void update(Personalization perso) {
		if (perso == null) {
			clear();
			return;
		}
		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				setFieldValue(i, extractValueOrDefault(getDatagroupContent(perso, FIELDS[i][1], dfApplEID), "---"));
			}
		} finally {
			updating = false;
		}
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Clears all value fields. */
	public void clear() {
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				setFieldValue(i, "");
			}
		} finally {
			updating = false;
		}
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Resets the global dirty status and the header marker. */
	private void resetChangeStatus() {
		dirty = false;
		updateHeaderText();
	}

	/**
	 * Sets the profile file name shown in the header while editing (the same name as
	 * in the flow bar below the pages).
	 *
	 * @param name the profile file name, or {@code null}
	 */
	public void setProfileName(String name) {
		this.profileName = name == null ? "" : name;
		if (editing) {
			updateHeaderText();
		}
	}

	/**
	 * Registers a callback invoked with the new edit state whenever edit mode is
	 * toggled (e.g. to disable profile selection while editing).
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setEditListener(Consumer<Boolean> listener) {
		this.editListener = listener;
	}

	/**
	 * Updates the title: "Retrieved Data" normally, or "Edit Retrieved Data - &lt;profile&gt;"
	 * while editing. A trailing "*" is appended whenever a value has been changed.
	 */
	private void updateHeaderText() {
		if (header == null || header.isDisposed()) {
			return;
		}
		String text = editing ? "Edit Retrieved Data - " + profileName : "Retrieved Data";
		if (dirty) {
			text += CHANGED_MARKER;
		}
		header.setText(text);
		header.getParent().layout(true, true);
	}

	/**
	 * Toggles edit mode: makes every value editable (and lighter) or read-only
	 * again, and updates the button label accordingly.
	 */
	private void setEditing(boolean editing) {
		this.editing = editing;
		Color bg = getDisplay().getSystemColor(editing ? SWT.COLOR_LIST_BACKGROUND : SWT.COLOR_WIDGET_BACKGROUND);
		for (Text value : valueFields) {
			if (value != null && !value.isDisposed()) {
				value.setEditable(editing);
				value.setBackground(bg);
			}
		}
		if (editButton != null && !editButton.isDisposed()) {
			editButton.setText(editing ? "Done" : "Edit");
			editButton.setToolTipText(editing ? "Stop editing the fields" : "Make the fields editable");
		}
		updateHeaderText();
		if (editListener != null) {
			editListener.accept(editing);
		}
	}

	/** Sets a single field's value (the change baseline) and its height. */
	private void setFieldValue(int index, String text) {
		Text value = valueFields[index];
		if (value == null || value.isDisposed()) {
			return;
		}
		value.setText(text);
		value.setToolTipText(text.isEmpty() ? null : text);
		originalValues[index] = text;
		if (fieldHeaders[index] != null && !fieldHeaders[index].isDisposed()) {
			fieldHeaders[index].setText(FIELDS[index][0]); // clear any change marker
		}
		applyFieldHeight(index);
	}

	/**
	 * Marks (or unmarks) the field's header with a "*" depending on whether its
	 * value differs from the loaded one, and keeps the global dirty status and the
	 * "Retrieved Data" header marker in sync.
	 */
	private void markChanged(int index) {
		Label fieldHeader = fieldHeaders[index];
		if (fieldHeader != null && !fieldHeader.isDisposed()) {
			boolean changed = !valueFields[index].getText().equals(originalValues[index]);
			fieldHeader.setText(FIELDS[index][0] + (changed ? CHANGED_MARKER : ""));
		}
		dirty = false;
		for (int i = 0; i < valueFields.length; i++) {
			if (valueFields[i] != null && !valueFields[i].isDisposed()
					&& !valueFields[i].getText().equals(originalValues[i])) {
				dirty = true;
				break;
			}
		}
		updateHeaderText();
	}

	/** @return {@code true} if at least one value has been changed since it was loaded. */
	public boolean isDirty() {
		return dirty;
	}

	/** Sizes a field to fit its content, but never below {@link #MIN_VISIBLE_LINES} lines. */
	private void applyFieldHeight(int index) {
		Text value = valueFields[index];
		if (value == null || value.isDisposed()) {
			return;
		}
		int natural = value.computeSize(VALUE_WIDTH, SWT.DEFAULT).y;
		((GridData) value.getLayoutData()).heightHint = Math.max(natural, minLinesHeight(value));
	}

	/**
	 * @return the height that fits {@link #MIN_VISIBLE_LINES} lines of the value's font.
	 */
	private int minLinesHeight(Text value) {
		GC gc = new GC(value);
		int lineHeight = gc.getFontMetrics().getHeight();
		gc.dispose();
		return lineHeight * MIN_VISIBLE_LINES + 10;
	}

	/**
	 * Recomputes the scrollable content size so the panel-level scrollbars appear
	 * whenever the content does not fully fit the visible area.
	 */
	private void refreshScrollMinSize() {
		if (scroll == null || scroll.isDisposed()) {
			return;
		}
		scroll.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
	}

	private String extractValueOrDefault(String value, String defaultValue) {
		return value == null || value.isBlank() ? defaultValue : value;
	}

	private String getDatagroupContent(Personalization perso, String fidAsString, CardObjectIdentifier dfParent) {
		String dgContent = null;
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(fidAsString)).getFileIdentifier(), dfParent);
			if (ef == null) {
				return null;
			}
			TlvDataObject obj = TlvDataObjectFactory.createTLVDataObject(ef.getContent());
			StringJoiner joiner = new StringJoiner(", ");
			extractPrimitiveStrings(joiner, obj);
			dgContent = joiner.toString();
		} catch (AccessDeniedException e) {
			logException(e.getMessage(), e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return dgContent;
	}

	private void extractPrimitiveStrings(StringJoiner joiner, TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitiveData) {
			joiner.add(getStringFromTlv(primitiveData));
		} else if (data instanceof ConstructedTlvDataObject constructedData) {
			for (TlvDataObject current : constructedData.getTlvDataObjectContainer().getTlvObjects()) {
				extractPrimitiveStrings(joiner, current);
			}
		}
	}

	private String getStringFromTlv(PrimitiveTlvDataObject tlv) {
		if (tlv.getTlvTag().equals(TlvConstants.TAG_IA5_STRING) || tlv.getTlvTag().equals(TlvConstants.TAG_PRINTABLE_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_NUMERIC_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.US_ASCII);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_UTF8_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.UTF_8);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_OCTET_STRING)) {
	        return bytesToHex(tlv.getValueField());
	    }
	    return new String(tlv.getValueField());
	}

	private String bytesToHex(byte[] bytes) {
	    StringBuilder sb = new StringBuilder(bytes.length * 2);
	    for (byte b : bytes) {
	        sb.append(String.format("%02X", b));
	    }
	    return sb.toString();
	}
}
