package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.Consumer;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.rcp.checkers.AndChecker;
import de.persosim.rcp.checkers.FieldCheckResult;
import de.persosim.rcp.checkers.HexChecker;
import de.persosim.rcp.checkers.IcaoDateChecker;
import de.persosim.rcp.checkers.IcaoStringChecker;
import de.persosim.rcp.checkers.LengthChecker;
import de.persosim.rcp.checkers.MultiLengthChecker;
import de.persosim.rcp.checkers.TextFieldChecker;
import de.persosim.rcp.checkers.UpperCaseTextFieldChecker;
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
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * Widget showing the eID data groups read from a personalization profile. It is embedded (together
 * with a {@link CredentialPanel}) in a {@link RetrievedDataPanel}, which provides the shared
 * scrollbar. This panel itself lays out at its natural height and does not scroll on its own. When
 * its content height changes it notifies its {@link #setLayoutListener(Runnable) layout listener}.
 * <p>
 * The "Retrieved Data" title holds an "Edit" button on the right. Toggling it makes all value fields
 * editable and lighter. Each value wraps at its width and always shows at least
 * {@link #MIN_VISIBLE_LINES} lines, growing to fit longer content.
 */
public class EIDPanel extends Composite {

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
	/** Per-field warning shown below the value while editing when its checker rejects the input. */
	private final Label[] fieldWarnings = new Label[FIELDS.length];
	/** Per-field value checker; {@code null} means no validation. */
	private final TextFieldChecker[] checkers = new TextFieldChecker[FIELDS.length];
	/** The last loaded (profile) value per field, used to detect edits. */
	private final String[] originalValues = new String[FIELDS.length];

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
	/** Invoked with the chosen target path when the user confirms saving on "Done". */
	private Consumer<String> saveHandler;
	/** The personalization currently displayed (the same instance held by the caller), or {@code null}. */
	private Personalization currentPerso;
	/** Own structured editing area for the Address (DG17), shown only while editing. */
	private PlaceEditPanel placePanel;
	/** The generic (comma-separated) Address (DG17) field block, shown while not editing. */
	private Composite placeTextComposite;
	/** Index of the Address (DG17) field in {@link #FIELDS}. */
	private int placeFieldIndex = -1;
	/** Notified when this panel's content height changes, so the enclosing scroll can update. */
	private Runnable layoutListener;

	/**
	 * @param parent         the parent composite
	 * @param showEditButton whether the header shows an "Edit" button (making the
	 *                       fields editable). When {@code false} the panel is
	 *                       view-only.
	 */
	public EIDPanel(Composite parent, boolean showEditButton) {
		super(parent, SWT.NONE);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout panelLayout = new GridLayout(1, false);
		panelLayout.marginWidth = 0;
		panelLayout.marginHeight = 0;
		panelLayout.verticalSpacing = 0;
		setLayout(panelLayout);

		createHeaderBar(this, showEditButton);

		// The fields lay out at their natural height. The enclosing RetrievedDataPanel provides the
		// (shared) scrollbar, so this panel does not scroll on its own.
		content = new Composite(this, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		content.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout layout = new GridLayout(3, true);
		// Minimal spacing so more fits before scrollbars are needed.
		layout.horizontalSpacing = 8;
		layout.verticalSpacing = 6;
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		content.setLayout(layout);

		for (int i = 0; i < FIELDS.length; i++) {
			Composite fieldBlock = createFieldBlock(content, FIELDS[i][0], i);
			if (OrderedFileList.FID_DG17.equals(FIELDS[i][1])) {
				placeFieldIndex = i;
				placeTextComposite = fieldBlock;
				createPlaceBlock(content, FIELDS[i][0]);
			}
			checkers[i] = createCheckerForFid(FIELDS[i][1]);
		}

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
			editButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> handleEditButton()));
		}
	}

	private Composite createFieldBlock(Composite parent, String labelText, int index) {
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
				if (editing) {
					validateField(index);
				}
				content.layout(true, true);
				refreshScrollMinSize();
			}
		});

		valueFields[index] = value;

		// Validation message, shown below the value only while a checker rejects the input.
		Label warning = new Label(fieldComposite, SWT.WRAP);
		warning.setForeground(getDisplay().getSystemColor(SWT.COLOR_RED));
		GridData warningData = new GridData(SWT.FILL, SWT.TOP, true, false);
		warningData.widthHint = VALUE_WIDTH;
		warningData.exclude = true;
		warning.setLayoutData(warningData);
		warning.setVisible(false);
		fieldWarnings[index] = warning;
		return fieldComposite;
	}

	/**
	 * Creates the structured {@link PlaceEditPanel} for the Address (DG17), spanning the full
	 * panel width. It is hidden (excluded from the layout) by default and only shown in place
	 * of the generic comma-separated Address field while editing (see {@link #setEditing}).
	 */
	private void createPlaceBlock(Composite parent, String labelText) {
		placePanel = new PlaceEditPanel(parent, labelText);
		GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
		gd.horizontalSpan = 3;
		gd.exclude = true;
		placePanel.setLayoutData(gd);
		placePanel.setVisible(false);
		placePanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		placePanel.setChangeListener(this::onPlaceChanged);
	}

	/** Recomputes the dirty state after the place panel changed and re-layouts the content. */
	private void onPlaceChanged() {
		dirty = false;
		for (int i = 0; i < valueFields.length; i++) {
			if (valueFields[i] != null && !valueFields[i].isDisposed()
					&& !valueFields[i].getText().equals(originalValues[i])) {
				dirty = true;
				break;
			}
		}
		if (!dirty && placePanel != null && placePanel.isDirty()) {
			dirty = true;
		}
		updateHeaderText();
		content.layout(true, true);
		refreshScrollMinSize();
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
		currentPerso = perso;
		updateEditButtonEnabled();
		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				setFieldValue(i, extractValueOrDefault(getDatagroupContent(perso, FIELDS[i][1], dfApplEID), ""));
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
		currentPerso = null;
		updateEditButtonEnabled();
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				setFieldValue(i, "");
			}
		} finally {
			updating = false;
		}
		if (placePanel != null && !placePanel.isDisposed()) {
			placePanel.clear();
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
	 * Sets the profile file name shown in the header (the same name as in the flow bar below the
	 * pages). It is appended to the title in both view and edit mode. A {@code null} or empty name
	 * hides the suffix.
	 *
	 * @param name the profile file name, or {@code null}
	 */
	public void setProfileName(String name) {
		this.profileName = name == null ? "" : name;
		updateHeaderText();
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
	 * Registers a callback invoked with the chosen target path when the user confirms
	 * saving the changed data on "Done".
	 *
	 * @param handler the callback, or {@code null} to clear it
	 */
	public void setSaveHandler(Consumer<String> handler) {
		this.saveHandler = handler;
	}

	/**
	 * Handles the Edit/Done button. Entering edit mode simply makes the fields editable.
	 * Pressing "Done" with unsaved changes asks whether to save. On confirmation a
	 * "Save As" file dialog is shown and, if a file is chosen, the registered save
	 * handler is invoked. Cancelling the save question discards the unsaved edits and
	 * finishes edit mode. Cancelling the file dialog keeps edit mode active so the user
	 * can retry.
	 */
	private void handleEditButton() {
		if (!editing) {
			setEditing(true);
			return;
		}
		// "Done" pressed. validateAll() marks fields (yellow = warning, red = error) and returns
		// false if at least one field is invalid (warning or error). Warnings are saveable as
		// entered. Errors are not written back, and the field's previous value is kept.
		boolean hasInvalid = !validateAll();
		if (hasInvalid) {
			MessageDialog dialog = new MessageDialog(getShell(), "Invalid data", null,
					"Some fields contain invalid values.\n\n"
							+ "Fields marked yellow (warnings) will be saved as entered.\n"
							+ "Fields marked red (errors) will be saved with their previous value.\n\n"
							+ "Do you want to continue?",
					MessageDialog.WARNING, new String[] { "Save", "Cancel" }, 1);
			if (dialog.open() != 0) {
				// "Cancel" (or dialog closed): no further checks. Discard the unsaved edits and
				// finish edit mode.
				revertChanges();
				setEditing(false);
				return;
			}
			// "Save": restore the previous value for every field in error, so it is saved unchanged.
			// Skip the "Save changes" confirmation below (the user already confirmed here).
			revertInvalidFields();
		}
		if (!hasInvalid && !dirty) {
			setEditing(false);
			return;
		}
		boolean confirmed = hasInvalid || MessageDialog.openConfirm(getShell(), "Save changes",
				"The retrieved data has been changed.\n\nDo you want to save it to a file?");
		if (!confirmed) {
			// Cancel: discard the unsaved edits and finish edit mode.
			revertChanges();
			setEditing(false);
			return;
		}
		String targetPath = openSaveFileDialog();
		if (targetPath == null || targetPath.trim().isEmpty()) {
			return; // Save dialog cancelled: stay in edit mode.
		}
		List<String> skipped = applyChangesToPerso();
		if (saveHandler != null) {
			saveHandler.accept(targetPath);
		}
		if (!skipped.isEmpty()) {
			MessageDialog.openWarning(getShell(), "Some fields not saved",
					"The following fields could not be written back to the profile and were saved unchanged:\n\n"
							+ String.join("\n", skipped));
		}
		rebaseline();
		setEditing(false);
	}

	/**
	 * Writes every changed field value back into the corresponding data group of the
	 * currently displayed personalization (the same instance the save handler then
	 * serializes). Mirrors the read path in {@link #getDatagroupContent}: the data
	 * group's TLV is re-parsed and its primitive values are replaced in the same order
	 * they were joined for display.
	 *
	 * @return the (human-readable) labels of fields that could not be written back and
	 *         were therefore left unchanged (empty if all changes were applied)
	 */
	private List<String> applyChangesToPerso() {
		List<String> skipped = new ArrayList<>();
		if (currentPerso == null) {
			return skipped;
		}
		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		for (int i = 0; i < valueFields.length; i++) {
			if (i == placeFieldIndex) {
				if (placePanel != null && placePanel.isDirty() && !writeBackPlace(dfApplEID)) {
					skipped.add(FIELDS[i][0].replace("\n", " "));
				}
				continue;
			}
			if (valueFields[i] == null || valueFields[i].isDisposed()) {
				continue;
			}
			String current = valueFields[i].getText();
			if (current.equals(originalValues[i])) {
				continue; // unchanged
			}
			if (!writeBackField(i, current, dfApplEID)) {
				skipped.add(FIELDS[i][0].replace("\n", " "));
			}
		}
		return skipped;
	}

	/**
	 * Applies one field's edited value to its data group. The data group content is
	 * re-parsed, its primitive value fields are replaced in DFS order with the
	 * comma-separated tokens of the new value (reversing the display encoding), and the
	 * re-encoded content is stored back into the {@link ElementaryFile}.
	 *
	 * @return {@code true} if the value was written back; {@code false} if it was
	 *         skipped (no such file, structure mismatch, or access denied), so the caller
	 *         can report it and the data group is not silently corrupted
	 */
	private boolean writeBackField(int index, String newValue, CardObjectIdentifier dfParent) {
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(currentPerso,
					new FileIdentifier(HexString.toByteArray(FIELDS[index][1])).getFileIdentifier(), dfParent);
			if (ef == null) {
				return false;
			}
			TlvDataObject obj = TlvDataObjectFactory.createTLVDataObject(ef.getContent());
			List<PrimitiveTlvDataObject> primitives = new ArrayList<>();
			collectPrimitives(primitives, obj);
			String[] tokens = newValue.split(", ", -1);
			if (primitives.isEmpty() || primitives.size() != tokens.length) {
				// The value is not a simple 1:1 list of the data group's primitives
				// (e.g. it contains ", " itself, or primitives were added/removed).
				// Skip it to avoid writing a malformed data group.
				return false;
			}
			for (int p = 0; p < primitives.size(); p++) {
				primitives.get(p).setValue(encodeStringForTlv(primitives.get(p), tokens[p]));
			}
			ef.setContent(obj.toByteArray());
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/** Loads the Address (DG17) content of the given personalization into the place panel. */
	private void loadPlace(Personalization perso, CardObjectIdentifier dfParent) {
		if (placePanel == null || placePanel.isDisposed()) {
			return;
		}
		byte[] content = null;
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(OrderedFileList.FID_DG17)).getFileIdentifier(), dfParent);
			if (ef != null) {
				content = ef.getContent();
			}
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		placePanel.load(content);
	}

	/**
	 * Writes the place panel's current content back into the Address (DG17) elementary file.
	 *
	 * @return {@code true} if the content was written; {@code false} if it was skipped (no such
	 *         file or access denied) so the caller can report it
	 */
	private boolean writeBackPlace(CardObjectIdentifier dfParent) {
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(currentPerso,
					new FileIdentifier(HexString.toByteArray(OrderedFileList.FID_DG17)).getFileIdentifier(), dfParent);
			if (ef == null) {
				return false;
			}
			byte[] content = placePanel.getContent();
			if (content == null) {
				return false;
			}
			ef.setContent(content);
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/** Collects the primitive TLV objects in depth-first order (mirrors {@link #extractPrimitiveStrings}). */
	private void collectPrimitives(List<PrimitiveTlvDataObject> out, TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitiveData) {
			out.add(primitiveData);
		} else if (data instanceof ConstructedTlvDataObject constructedData) {
			for (TlvDataObject current : constructedData.getTlvDataObjectContainer().getTlvObjects()) {
				collectPrimitives(out, current);
			}
		}
	}

	/** Encodes a display string back to a primitive's value bytes (reverse of {@link #getStringFromTlv}). */
	private byte[] encodeStringForTlv(PrimitiveTlvDataObject tlv, String value) {
		TlvTag tag = tlv.getTlvTag();
		if (tag.equals(TlvConstants.TAG_IA5_STRING) || tag.equals(TlvConstants.TAG_PRINTABLE_STRING)
				|| tag.equals(TlvConstants.TAG_NUMERIC_STRING)) {
			return value.getBytes(StandardCharsets.US_ASCII);
		} else if (tag.equals(TlvConstants.TAG_UTF8_STRING)) {
			return value.getBytes(StandardCharsets.UTF_8);
		} else if (tag.equals(TlvConstants.TAG_OCTET_STRING)) {
			return HexString.toByteArray(value);
		}
		return value.getBytes();
	}

	/** Opens a standard "Save As" file dialog for the profile and returns the chosen path (or {@code null}). */
	private String openSaveFileDialog() {
		FileDialog fileDialog = new FileDialog(getShell(), SWT.SAVE);
		fileDialog.setText("Save profile file");
		fileDialog.setFilterExtensions(new String[] { "*.perso", "*.*" });
		fileDialog.setFilterNames(new String[] { "Perso files (*.perso)", "All files (*.*)" });
		if (!profileName.isEmpty()) {
			fileDialog.setFileName(profileName);
		}
		fileDialog.setOverwrite(true);
		return fileDialog.open();
	}

	/** Restores every field to its last loaded value and clears all change markers (discards unsaved edits). */
	private void revertChanges() {
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				if (valueFields[i] != null && !valueFields[i].isDisposed()) {
					setFieldValue(i, originalValues[i]);
				}
			}
		} finally {
			updating = false;
		}
		if (placePanel != null && !placePanel.isDisposed()) {
			placePanel.revert();
		}
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Adopts the current field values as the new change baseline and clears all change markers. */
	private void rebaseline() {
		for (int i = 0; i < valueFields.length; i++) {
			if (valueFields[i] != null && !valueFields[i].isDisposed()) {
				originalValues[i] = valueFields[i].getText();
			}
			if (fieldHeaders[i] != null && !fieldHeaders[i].isDisposed()) {
				fieldHeaders[i].setText(FIELDS[i][0]);
			}
		}
		if (placePanel != null && !placePanel.isDisposed()) {
			placePanel.rebaseline();
		}
		resetChangeStatus();
	}

	/**
	 * Updates the title: "Retrieved Data - &lt;profile&gt;" normally, or
	 * "Edit Retrieved Data - &lt;profile&gt;" while editing. The " - &lt;profile&gt;" suffix is
	 * omitted while no profile name is set. A trailing "*" is appended whenever a value has been
	 * changed.
	 */
	private void updateHeaderText() {
		if (header == null || header.isDisposed()) {
			return;
		}
		String base = editing ? "Edit Retrieved Data" : "Retrieved Data";
		String text = profileName.isEmpty() ? base : base + " - " + profileName;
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
		for (int i = 0; i < valueFields.length; i++) {
			Text value = valueFields[i];
			if (value != null && !value.isDisposed()) {
				value.setEditable(editing);
				value.setBackground(bg);
			}
			// Entering edit mode: validate current values. Leaving: clear any validation feedback.
			if (editing) {
				validateField(i);
			} else {
				clearWarning(i);
			}
		}
		updatePlaceEditing(editing);
		if (editButton != null && !editButton.isDisposed()) {
			editButton.setText(editing ? "Done" : "Edit");
			editButton.setToolTipText(editing ? "Stop editing the fields" : "Make the fields editable");
		}
		updateHeaderText();
		content.layout(true, true);
		refreshScrollMinSize();
		if (editListener != null) {
			editListener.accept(editing);
		}
	}

	/**
	 * Switches the Address (DG17) cell between the generic comma-separated text field (shown
	 * while not editing) and the structured {@link PlaceEditPanel} (shown while editing).
	 * Entering edit mode loads the panel from the current personalization. Leaving it refreshes
	 * the comma-separated field so it reflects any changes made in the panel.
	 */
	private void updatePlaceEditing(boolean editing) {
		if (placePanel == null || placePanel.isDisposed()) {
			return;
		}
		if (editing) {
			DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
					HexString.toByteArray(DefaultPersonalization.AID_EID));
			loadPlace(currentPerso, dfApplEID);
			placePanel.setEditable(true);
		}
		setCellVisible(placePanel, editing);
		setCellVisible(placeTextComposite, !editing);
		if (!editing) {
			refreshPlaceText();
		}
	}

	/** Shows or hides a cell composite by toggling its visibility and grid exclusion. */
	private void setCellVisible(Composite cell, boolean visible) {
		if (cell == null || cell.isDisposed()) {
			return;
		}
		cell.setVisible(visible);
		if (cell.getLayoutData() instanceof GridData gd) {
			gd.exclude = !visible;
		}
	}

	/** Re-reads the Address (DG17) into the comma-separated text field from the current personalization. */
	private void refreshPlaceText() {
		if (currentPerso == null || placeFieldIndex < 0) {
			return;
		}
		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		updating = true;
		try {
			setFieldValue(placeFieldIndex, extractValueOrDefault(
					getDatagroupContent(currentPerso, FIELDS[placeFieldIndex][1], dfApplEID), ""));
		} finally {
			updating = false;
		}
	}

	/** Enables the "Edit" button only when a profile is loaded, and disables (greys out) it otherwise. */
	private void updateEditButtonEnabled() {
		if (editButton != null && !editButton.isDisposed()) {
			editButton.setEnabled(currentPerso != null);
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
		if (!dirty && placePanel != null && placePanel.isDirty()) {
			dirty = true;
		}
		updateHeaderText();
	}

	/** @return {@code true} if at least one value has been changed since it was loaded. */
	public boolean isDirty() {
		return dirty;
	}

	/**
	 * Returns the value checker for a data-group field. Names (DG4 to DG7, DG13) and the Place
	 * of Birth (DG9) use {@link UpperCaseTextFieldChecker}. DG9 is validated as its {@code ", "}
	 * -joined place string as a whole. Dates (DG3, DG8) require a valid ICAO date, country codes
	 * (DG2, DG10) a valid ICAO string of allowed length, and the Document Type (DG1) a two-character
	 * ICAO string. The Municipality ID (DG18) is validated as the hex encoding of its octet string.
	 * The Address (DG17), a set of structured places with no single value field, is left unchecked
	 * ({@code null}) here and validated per sub-field inside {@link PlaceEditPanel} instead.
	 *
	 * @param fid the data group's file identifier (an {@code OrderedFileList.FID_DGnn} constant)
	 * @return the checker to apply, or {@code null} for no validation
	 */
	private TextFieldChecker createCheckerForFid(String fid) {
		if (OrderedFileList.FID_DG1.equals(fid)) {
			return new AndChecker(new LengthChecker(2, 2), new IcaoStringChecker());
		} else if (OrderedFileList.FID_DG2.equals(fid) || OrderedFileList.FID_DG10.equals(fid)) {
			return new AndChecker(new MultiLengthChecker(1, 3), new IcaoStringChecker());
		} else if (OrderedFileList.FID_DG3.equals(fid) || OrderedFileList.FID_DG8.equals(fid)) {
			return new AndChecker(new LengthChecker(8, 8), new IcaoDateChecker(true));
		} else if (OrderedFileList.FID_DG4.equals(fid) || OrderedFileList.FID_DG5.equals(fid)
				|| OrderedFileList.FID_DG6.equals(fid) || OrderedFileList.FID_DG7.equals(fid)
				|| OrderedFileList.FID_DG9.equals(fid) || OrderedFileList.FID_DG13.equals(fid)) {
			// DG9 (Place of Birth, a GeneralPlace) is validated as its joined place string
			return new UpperCaseTextFieldChecker();
		} else if (OrderedFileList.FID_DG18.equals(fid)) {
			return new HexChecker();
		}
		return null; // DG17: set of structured places, no single value field to check
	}

	/**
	 * Runs the field's {@link TextFieldChecker} (if any) against its current value,
	 * highlighting the field and showing the reason on failure (red = error, yellow = warning).
	 *
	 * @return the field's {@link FieldCheckResult}; {@link FieldCheckResult#OK} when the field
	 *         has no checker or cannot be checked
	 */
	private FieldCheckResult validateField(int index) {
		Text value = valueFields[index];
		TextFieldChecker checker = checkers[index];
		if (value == null || value.isDisposed() || checker == null) {
			return FieldCheckResult.OK; // no validation configured for this field
		}
		FieldCheckResult result = checker.check(value);
		Label warning = fieldWarnings[index];
		if (warning != null && !warning.isDisposed()) {
			String reason = result.getReason();
			boolean show = !reason.isEmpty();
			warning.setText(reason);
			warning.setToolTipText(show ? reason : null);
			warning.setVisible(show);
			((GridData) warning.getLayoutData()).exclude = !show;
			warning.getParent().requestLayout();
		}
		switch (result.getState()) {
		case ERROR:
			value.setBackground(getDisplay().getSystemColor(SWT.COLOR_RED));
			break;
		case WARNING:
			value.setBackground(getDisplay().getSystemColor(SWT.COLOR_YELLOW));
			break;
		case OK:
		default:
			value.setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
			break;
		}
		return result;
	}

	/** Validates every field and relayouts. Returns {@code false} if at least one is a warning or error. */
	private boolean validateAll() {
		boolean allValid = true;
		for (int i = 0; i < valueFields.length; i++) {
			if (validateField(i).getState() != FieldCheckResult.State.OK) {
				allValid = false;
			}
		}
		content.layout(true, true);
		refreshScrollMinSize();
		return allValid;
	}

	/** Hides and clears a field's validation message (used when leaving edit mode). */
	private void clearWarning(int index) {
		Label warning = fieldWarnings[index];
		if (warning != null && !warning.isDisposed()) {
			warning.setText("");
			warning.setToolTipText(null);
			warning.setVisible(false);
			((GridData) warning.getLayoutData()).exclude = true;
		}
	}

	/** @return {@code true} if the field has a checker that currently reports an ERROR (red). */
	private boolean isFieldInError(int index) {
		Text value = valueFields[index];
		TextFieldChecker checker = checkers[index];
		if (value == null || value.isDisposed() || checker == null) {
			return false;
		}
		return checker.check(value).getState() == FieldCheckResult.State.ERROR;
	}

	/**
	 * Restores every field currently in error (red) to its loaded value, so that saving
	 * keeps the loaded value and drops the invalid entry. Warning (yellow) fields are left as
	 * entered. Runs with the modify listener suppressed. The red highlight is cleared when edit
	 * mode ends.
	 */
	private void revertInvalidFields() {
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				if (isFieldInError(i)) {
					setFieldValue(i, originalValues[i]);
				}
			}
		} finally {
			updating = false;
		}
		content.layout(true, true);
		refreshScrollMinSize();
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
	 * Re-lays this panel out after its content height changed and notifies the {@link #layoutListener}
	 * (set by the enclosing {@link RetrievedDataPanel}) so the shared scrollbar can be recomputed.
	 */
	private void refreshScrollMinSize() {
		if (isDisposed()) {
			return;
		}
		layout(true, true);
		if (layoutListener != null) {
			layoutListener.run();
		}
	}

	/**
	 * Registers a callback invoked whenever this panel's content height changes (a field grew, a
	 * validation message appeared, edit mode toggled, …), so the enclosing scroll container can
	 * recompute its scrollbar.
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setLayoutListener(Runnable listener) {
		this.layoutListener = listener;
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
