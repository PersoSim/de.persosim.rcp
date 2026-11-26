package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ScrollBar;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.checkers.AndChecker;
import de.persosim.simulator.checkers.Din91379CharacterSet;
import de.persosim.simulator.checkers.Din91379Checker;
import de.persosim.simulator.checkers.FieldCheckResult;
import de.persosim.simulator.checkers.HexChecker;
import de.persosim.simulator.checkers.IcaoDateChecker;
import de.persosim.simulator.checkers.IcaoStringChecker;
import de.persosim.simulator.checkers.LengthChecker;
import de.persosim.simulator.checkers.MultiLengthChecker;
import de.persosim.simulator.checkers.OptionalChecker;
import de.persosim.simulator.checkers.UpperCaseChecker;
import de.persosim.simulator.checkers.ValueChecker;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.perso.mapper.CommunityIdMapper;
import de.persosim.simulator.perso.mapper.IcaoCountryList;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Oid;
import de.persosim.simulator.protocols.auxVerification.AuxOid;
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
 * editable and lighter. Each value wraps at its width and is between {@link #MIN_VISIBLE_LINES} and
 * {@link #MAX_VISIBLE_LINES} lines tall. Longer content is scrollable within the field.
 */
public class EIDPanel extends Composite implements ProfileSectionPanel {

	private static final String RIGHT_PANEL = "rightPanel";
	/** Width of a single value block. */
	private static final int VALUE_WIDTH = 140;
	/** Width of a whole field block (header + value). */
	private static final int FIELD_WIDTH = 180;
	/** Minimum number of text lines a value field always shows. */
	private static final int MIN_VISIBLE_LINES = 1;
	/** Maximum number of text lines a value field is sized to (longer content scrolls). */
	private static final int MAX_VISIBLE_LINES = 2;

	/** Field label texts paired with the data-group FID they read from. */
	private static final String[][] FIELDS = {
			{ "DG5: Family name", OrderedFileList.FID_DG5 },
			{ "DG13: Birth name", OrderedFileList.FID_DG13 },
			{ "DG4: Given name(s)", OrderedFileList.FID_DG4 },
			{ "DG7: Doctoral degree", OrderedFileList.FID_DG7 },
			{ "DG8: Date of birth", OrderedFileList.FID_DG8 },
			{ "DG9: Place of birth", OrderedFileList.FID_DG9 },
			{ "DG17: Address", OrderedFileList.FID_DG17 },
			{ "DG1: Document type", OrderedFileList.FID_DG1 },
			{ "DG10: Nationality", OrderedFileList.FID_DG10 },
			{ "DG6: Religious/\nartistic name", OrderedFileList.FID_DG6 },
			{ "DG2: Issuing country", OrderedFileList.FID_DG2 },
			{ "DG3: Valid until", OrderedFileList.FID_DG3 },
			{ "DG18: Municipality ID", OrderedFileList.FID_DG18 },
			// Only a residence permit (eAT) carries these two. For every other card type the row is hidden
			// (see applyResidencePermitVisibility). They are the last two entries, so the three-column grid
			// puts them next to each other in a row of their own.
			{ "DG19: Residence permit I", OrderedFileList.FID_DG19 },
			{ "DG20: Residence permit II", OrderedFileList.FID_DG20 } };

	/** The description a {@link #DOC_TYPES} entry carries when its code means "residence permit". */
	private static final String RESIDENCE_PERMIT_TYPE = "Residence Permit";

	/** How many characters a document type has, i.e. when a typed one counts as complete. */
	private static final int DOC_TYPE_LENGTH = 2;

	/** The Document Type (DG1) "Types" dropdown: each entry is {@code {code, description (tooltip)}}. */
	private static final String[][] DOC_TYPES = {
			{ "AF", RESIDENCE_PERMIT_TYPE },
			{ "AR", RESIDENCE_PERMIT_TYPE },
			{ "AS", RESIDENCE_PERMIT_TYPE },
			{ "ID", "nPA" },
			{ "UB", "eID card for union citizens" } };

	/** Label of the Document Type (DG1) dropdown row that switches the field to free-text entry. */
	private static final String FREE_TEXT_ROW = "<Free text>";

	/** Marker appended to a header when its value has been changed while editing. */
	private static final String CHANGED_MARKER = " *";
	/** What separates the parts of a data group in its read-only text (an address, a place of birth). */
	static final String VALUE_SEPARATOR = ", ";

	private final Text[] valueFields = new Text[FIELDS.length];
	/** Per-field frame. Its title is the field label (with a "*" appended while the value is changed). */
	private final Group[] fieldGroups = new Group[FIELDS.length];
	/** Per-field warning shown below the value while editing when its checker rejects the input. */
	private final Label[] fieldWarnings = new Label[FIELDS.length];
	/** Per-field value checker; {@code null} means no validation. */
	private final ValueChecker[] checkers = new ValueChecker[FIELDS.length];
	/** The last loaded (profile) value per field, used to detect edits. */
	private final String[] originalValues = new String[FIELDS.length];

	private final Composite content;
	private boolean editing;
	/** Set while values are updated programmatically to suppress the grow-on-edit listener. */
	private boolean updating;
	/** Global edit status: {@code true} once at least one value has been changed. */
	private boolean dirty;
	/** Notified when this section's dirty state may have changed (so the container updates its header). */
	private Runnable changeListener;
	/** The personalization currently displayed (the same instance held by the caller), or {@code null}. */
	private Personalization currentPerso;
	/** Own structured editing area for the Address (DG17), shown only while editing. */
	private PlaceEditPanel placePanel;
	/** The generic (comma-separated) Address (DG17) field block, shown while not editing. */
	private Composite placeTextComposite;
	/** Index of the Address (DG17) field in {@link #FIELDS}. */
	private int placeFieldIndex = -1;
	/** Index of the Municipality ID (DG18) field in {@link #FIELDS}, or -1. */
	private int municipalityFieldIndex = -1;
	/** "Browse for Replacement" / "Save data" buttons under the Municipality ID (DG18), shown only while editing. */
	private Composite municipalityButtons;
	/** Lazily built mapper (DG17 address to DG18 value); {@code communityMapperLoaded} guards one-time init. */
	private CommunityIdMapper communityIdMapper;
	private boolean communityMapperLoaded;
	/** The "Types" dropdown next to the Document Type (DG1) value field, shown only while editing. */
	private CodeSuggestionCombo docTypeCombo;
	/** The two data groups of a residence permit, in the order of their fields. */
	private static final int[] RESIDENCE_PERMIT_DGS = { 19, 20 };
	/** Indices of the two residence-permit fields in {@link #FIELDS}; -1 before they are built. */
	private int residencePermitIndexI = -1;
	private int residencePermitIndexII = -1;
	/** Whether the residence-permit row is shown, i.e. whether this profile is a residence permit. */
	private boolean residencePermitShown;
	/**
	 * Whether DG19 or DG20 was present when the profile was read. The row is shown for every residence
	 * permit, also where the card does not have the data group, and saving keeps that state: a data group
	 * that was absent and stayed empty is not created (see {@link #writeBackResidencePermit()}).
	 */
	private final boolean[] residencePermitPresentOnLoad = new boolean[RESIDENCE_PERMIT_DGS.length];
	/** {@code true} once the row was added or removed in this edit, so saving has to create/remove the DGs. */
	private boolean residencePermitStructureChanged;
	/** The document type the field held before the running change, restored when a removal is cancelled. */
	private String documentTypeBeforeChange = "";
	/** Index of the Document Type (DG1) field in {@link #FIELDS}, or -1. */
	private int docTypeFieldIndex = -1;
	/** The country-code dropdown next to the Nationality (DG10) value field, shown only while editing. */
	private CodeSuggestionCombo nationalityCombo;
	/** Index of the Nationality (DG10) field in {@link #FIELDS}, or -1. */
	private int nationalityFieldIndex = -1;
	/** Lazily loaded ICAO country codes/names; {@code icaoCountriesLoaded} guards one-time init. */
	private IcaoCountryList icaoCountryList;
	private boolean icaoCountriesLoaded;
	/** Notified when this panel's content height changes, so the enclosing scroll can update. */
	private Runnable layoutListener;

	/**
	 * @param parent the parent composite
	 */
	public EIDPanel(Composite parent) {
		super(parent, SWT.NONE);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		GridLayout panelLayout = new GridLayout(1, false);
		panelLayout.marginWidth = 0;
		panelLayout.marginHeight = 0;
		panelLayout.verticalSpacing = 0;
		setLayout(panelLayout);

		// The overall title bar with the Edit/Done button lives in the enclosing RetrievedDataPanel
		// (fixed, non-scrolling). Here the eID data groups sit inside a titled "eID" frame (an SWT
		// Group, which cannot be subclassed, so it is nested). The fields lay out at their natural
		// height. The container provides the shared scrollbar.
		Group frame = new Group(this, SWT.NONE);
		frame.setText("eID");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "eidTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frame.setLayout(frameLayout);

		content = new Composite(frame, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		content.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout layout = new GridLayout(3, true);
		// Minimal spacing so more fits before scrollbars are needed.
		layout.horizontalSpacing = 8;
		layout.verticalSpacing = 6;
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		content.setLayout(layout);

		for (int i = 0; i < FIELDS.length; i++) {
			Composite fieldBlock = createFieldBlock(content, FIELDS[i][0], i);
			if (OrderedFileList.FID_DG17.equals(FIELDS[i][1])) {
				placeFieldIndex = i;
				placeTextComposite = fieldBlock;
				createPlaceBlock(content, FIELDS[i][0]);
			} else if (OrderedFileList.FID_DG18.equals(FIELDS[i][1])) {
				municipalityFieldIndex = i;
				createMunicipalityButtons(fieldBlock, i);
			} else if (OrderedFileList.FID_DG19.equals(FIELDS[i][1])) {
				residencePermitIndexI = i;
			} else if (OrderedFileList.FID_DG20.equals(FIELDS[i][1])) {
				residencePermitIndexII = i;
			}
			checkers[i] = createCheckerForFid(FIELDS[i][1]);
		}

		// Initialise the empty state, the field heights and the read-only styling.
		clear();
		setEditing(false);
	}

	/** The single-line Group title for a field label (any newline used for wrapping collapsed to a space). */
	private static String groupTitle(String labelText) {
		return labelText.replace("\n", " ");
	}

	/** The Document Type (DG1) tooltip detail lines ("code = description"), built from {@link #DOC_TYPES}. */
	private static String docTypeTooltipDetail() {
		StringBuilder sb = new StringBuilder();
		for (String[] entry : DOC_TYPES) {
			if (!sb.isEmpty()) {
				sb.append('\n');
			}
			sb.append(entry[0]).append(" = ").append(entry[1]);
		}
		return sb.toString();
	}

	/** Builds one field as a titled {@link Group} (title = field label) holding the value field and its warning. */
	private Composite createFieldBlock(Composite parent, String labelText, int index) {
		// Each field is its own titled Group. The title is the field label (e.g. "DG1: Document Type").
		Group fieldGroup = new Group(parent, SWT.NONE);
		fieldGroup.setText(groupTitle(labelText));
		// Some fields add explanatory tooltip lines below the title (line 1): the Municipality ID (DG18)
		// notes its hex encoding, and the Document Type (DG1) lists the document-type codes.
		String tooltip = groupTitle(labelText);
		if (OrderedFileList.FID_DG18.equals(FIELDS[index][1])) {
			tooltip += "\nBinary data as hexadecimal string";
		} else if (OrderedFileList.FID_DG1.equals(FIELDS[index][1])) {
			tooltip += "\n" + docTypeTooltipDetail();
		} else if (OrderedFileList.FID_DG19.equals(FIELDS[index][1])) {
			// BSI TR-03127: the notes of a residence permit, free text, as shown in the card's notes field.
			tooltip += "\nResidence permit (eAT) only: the notes printed on the card";
		} else if (OrderedFileList.FID_DG20.equals(FIELDS[index][1])) {
			tooltip += "\nResidence permit (eAT) only: the notes that do not fit on the card\n(the supplementary sheet)";
		}
		fieldGroup.setToolTipText(tooltip);
		// A field-level frame: same colour as the section title, but not bold (see css/default.css).
		fieldGroup.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldTitle");
		GridData fieldData = new GridData(SWT.FILL, SWT.TOP, true, false);
		fieldData.widthHint = FIELD_WIDTH;
		fieldGroup.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 6;
		fieldLayout.marginHeight = 6;
		fieldLayout.verticalSpacing = 3;
		fieldGroup.setLayout(fieldLayout);

		fieldGroups[index] = fieldGroup;

		// Document Type (DG1) and Nationality (DG10) have no field of their own: the editable row of their
		// suggestion dropdown is the field.
		boolean isDocType = OrderedFileList.FID_DG1.equals(FIELDS[index][1]);
		boolean isNationality = OrderedFileList.FID_DG10.equals(FIELDS[index][1]);
		if (isDocType) {
			docTypeFieldIndex = index;
		} else if (isNationality) {
			nationalityFieldIndex = index;
		}

		Text value;
		if (isDocType || isNationality) {
			// Document Type (DG1) and Nationality (DG10) have no input field of their own: the dropdown's
			// top row is the value field. In edit mode it is typeable and thus doubles as the free-text
			// entry, and whatever it shows (a picked code or free text) is the value. The checker is attached
			// to that field.
			if (isDocType) {
				createDocTypeCombo(fieldGroup);
				value = docTypeCombo.getTextControl();
			} else {
				createNationalityCombo(fieldGroup);
				value = nationalityCombo.getTextControl();
			}
		} else {
			// Multi-line, wrapping value sized to its content but capped at MAX_VISIBLE_LINES lines. Longer
			// content scrolls within the field (V_SCROLL). Read-only until the Edit button is pressed.
			value = new Text(fieldGroup, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
			value.setEditable(false);
			// A data group may carry a character made of a base letter and a combining mark, and a backspace
			// has to take the whole of it, not the mark alone (ValidatedInput.deleteWholeCharacters).
			ValidatedInput.deleteWholeCharacters(value);
			value.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
			GridData valueData = new GridData(SWT.FILL, SWT.TOP, true, false);
			valueData.widthHint = VALUE_WIDTH;
			value.setLayoutData(valueData);
		}
		// While editing, let the field grow with the typed text and mark changes.
		value.addModifyListener(e -> {
			if (!updating) {
				applyFieldHeight(index);
				markChanged(index);
				if (editing) {
					validateField(index);
				}
				if (isDocType) {
					// One widget for value and picker: only the tooltip (the entry's description) follows.
					updateDocTypeComboTooltip();
					// A residence permit has DG19/DG20 and no other card type has them, so the row follows
					// the document type as soon as a complete one is in the field.
					handleDocumentTypeChanged(value.getText());
				}
				if (isNationality) {
					// One widget for value and picker: only the tooltip (the country name) follows.
					updateNationalityTooltips(value.getText().trim());
				}
				content.layout(true, true);
				refreshScrollMinSize();
			}
		});

		valueFields[index] = value;

		// Validation message, shown below the value only while a checker rejects the input, prefixed
		// with the symbol of the result (see ValidatedInput.createFinding).
		GridData warningData = new GridData(SWT.FILL, SWT.TOP, true, false);
		warningData.widthHint = VALUE_WIDTH;
		fieldWarnings[index] = ValidatedInput.createFinding(fieldGroup, warningData);
		return fieldGroup;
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
		placePanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		placePanel.setChangeListener(this::onPlaceChanged);
	}

	/**
	 * Adds the "Browse for Replacement" / "Save data" buttons below the Municipality ID (DG18) value
	 * field (whose value is the hex encoding of the octet-string content). "Browse for Replacement"
	 * loads a binary file and stores its hex encoding as the field value; "Save data" writes the
	 * field's current value (interpreted as hex) back to a binary file. The buttons are shown only
	 * while editing (see {@link #setEditing}).
	 */
	private void createMunicipalityButtons(Composite fieldBlock, int index) {
		municipalityButtons = new Composite(fieldBlock, SWT.NONE);
		municipalityButtons.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
		gd.exclude = true;
		municipalityButtons.setLayoutData(gd);
		municipalityButtons.setVisible(false);
		GridLayout buttonLayout = new GridLayout(1, false);
		buttonLayout.marginWidth = 0;
		buttonLayout.marginHeight = 0;
		buttonLayout.verticalSpacing = 3;
		municipalityButtons.setLayout(buttonLayout);

		Button replace = new Button(municipalityButtons, SWT.PUSH);
		replace.setText("Browse for Replacement");
		replace.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		replace.addListener(SWT.Selection, e -> browseMunicipalityReplacement(index));

		Button save = new Button(municipalityButtons, SWT.PUSH);
		save.setText("Save data");
		save.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		save.addListener(SWT.Selection, e -> saveMunicipalityData(index));
	}

	/** Loads a binary file and stores its hex encoding as the Municipality ID (DG18) field value. */
	private void browseMunicipalityReplacement(int index) {
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.OPEN);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_MUNICIPALITY_ID);
		fileDialog.setText("Open");
		fileDialog.setFilterExtensions(new String[] { "*.bin", PersoSimFileDialog.ALL_FILES_PATTERN });
		fileDialog.setFilterNames(new String[] { "Binary files (*.bin)", PersoSimFileDialog.ALL_FILES_NAME });
		String selection = fileDialog.openDlg();
		if (selection == null) {
			return;
		}
		try {
			byte[] data = Files.readAllBytes(Paths.get(selection));
			// Setting the text fires the modify listener (marks changed, validates, re-layouts).
			valueFields[index].setText(HexString.encode(data));
		} catch (IOException | RuntimeException e) {
			BasicLogger.logException(EIDPanel.class, "File could not be read", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), "Error", "File could not be read.");
		}
	}

	/** Writes the Municipality ID (DG18) field value (interpreted as hex) back to a binary file. */
	private void saveMunicipalityData(int index) {
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.SAVE);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_MUNICIPALITY_ID);
		fileDialog.setText("Save");
		fileDialog.setFilterExtensions(new String[] { "*.bin", PersoSimFileDialog.ALL_FILES_PATTERN });
		fileDialog.setFilterNames(new String[] { "Binary files (*.bin)", PersoSimFileDialog.ALL_FILES_NAME });
		fileDialog.setOverwrite(true);
		String selection = fileDialog.openDlg();
		if (selection == null) {
			return;
		}
		try {
			Files.write(Paths.get(selection), HexString.toByteArray(valueFields[index].getText()));
		} catch (IOException | RuntimeException e) {
			BasicLogger.logException(EIDPanel.class, "File could not be written", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), "Error", "File could not be written.");
		}
	}

	/**
	 * Creates the Document Type (DG1) dropdown. Its editable top row is the value field (see
	 * {@link CodeSuggestionCombo#getTextControl()}), so a code can be picked from {@link #DOC_TYPES} or
	 * typed as free text in the same place. The tooltip reflects the shown entry's description.
	 */
	private void createDocTypeCombo(Composite parent) {
		docTypeCombo = new CodeSuggestionCombo(parent);
		List<String> codes = new ArrayList<>();
		List<String> descriptions = new ArrayList<>();
		// A row in front of the predefined ones, shown as FREE_TEXT_ROW: its code is empty, so picking it
		// clears the value and makes the top row typeable for entering free text. Picking a predefined
		// code keeps the row read-only.
		codes.add("");
		descriptions.add(FREE_TEXT_ROW);
		for (String[] docType : DOC_TYPES) {
			codes.add(docType[0]);
			descriptions.add(docType[1]);
		}
		docTypeCombo.setItems(codes, descriptions);
		docTypeCombo.setSelectedCode("");
		GridData comboData = new GridData(SWT.FILL, SWT.TOP, true, false);
		comboData.widthHint = VALUE_WIDTH;
		docTypeCombo.setLayoutData(comboData);
		docTypeCombo.setSelectionListener(this::onDocTypeComboSelected);
	}

	/**
	 * Reacts to a picked entry. The code is already in the top row, which is the value field, so only
	 * the tooltip and the row's editability have to follow: the empty row means "enter it yourself" and
	 * makes the row typeable, a predefined code keeps it read-only. The field's modify listener marks the
	 * change and validates.
	 *
	 * @param code the picked code, empty for the free-text row
	 */
	private void onDocTypeComboSelected(String code) {
		updateDocTypeComboTooltip();
		if (!editing || docTypeCombo == null || docTypeCombo.isDisposed()) {
			return;
		}
		boolean freeText = code == null || code.isBlank();
		docTypeCombo.setEditable(freeText);
		if (freeText) {
			docTypeCombo.getTextControl().setFocus();
		}
	}

	/** Sets the dropdown tooltip to the shown entry's description. Free text has none. */
	private void updateDocTypeComboTooltip() {
		if (docTypeCombo == null || docTypeCombo.isDisposed()) {
			return;
		}
		String description = docTypeCombo.getDescription(docTypeCombo.getSelectedCode());
		if (FREE_TEXT_ROW.equals(description)) {
			// The free-text row's label is a placeholder, not a description of the value.
			description = "";
		}
		docTypeCombo.setToolTipText(description.isEmpty() ? null : description);
	}

	/**
	 * Shows the "Types" dropdown only while editing. The Document Type (DG1) value field is half width
	 * (dropdown beside it) in edit mode and full width otherwise. On entering edit mode the dropdown is
	 * synced to the current value.
	 */
	private void updateDocTypeEditing(boolean editing) {
		if (docTypeCombo == null || docTypeCombo.isDisposed() || docTypeFieldIndex < 0) {
			return;
		}
		// Outside edit mode the dropdown button is hidden, so the value shows up as a plain text field. The
		// row is typeable only for a value that is not one of the predefined codes, i.e. free text, the
		// same rule the free-text row applies when picked.
		docTypeCombo.setPickerVisible(editing);
		docTypeCombo.setEditable(editing && !isPredefinedDocType(docTypeCombo.getSelectedCode()));
		updateDocTypeComboTooltip();
	}

	/**
	 * @param value the shown Document Type (DG1) value
	 * @return whether it is one of the predefined codes, which are picked from the list, not typed
	 */
	private static boolean isPredefinedDocType(String value) {
		String candidate = value == null ? "" : value.trim();
		for (String[] docType : DOC_TYPES) {
			if (docType[0].equals(candidate)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Creates the Nationality (DG10) dropdown. Its editable top row is the value field (see
	 * {@link CodeSuggestionCombo#getTextControl()}), so an ICAO code from {@code iso3166-1.json} can be
	 * picked or free text typed in the same place. The tooltip always shows the country name of
	 * the shown code. The leading {@link #FREE_TEXT_ROW} entry switches the row to free-text entry, which
	 * also covers an empty DG10 (e.g. ID cards issued before 01.11.2019).
	 */
	private void createNationalityCombo(Composite parent) {
		nationalityCombo = new CodeSuggestionCombo(parent);
		List<String> codes = new ArrayList<>();
		List<String> names = new ArrayList<>();
		codes.add(""); // no code: picking this row clears the value and makes the field typeable
		names.add(FREE_TEXT_ROW);
		IcaoCountryList countries = icaoCountryList();
		if (countries != null) {
			for (String code : countries.getIcaoCodes()) {
				codes.add(code);
				String name = countries.getName(code);
				names.add(name == null ? "" : name);
			}
		}
		nationalityCombo.setItems(codes, names);
		nationalityCombo.setSelectedCode("");
		GridData comboData = new GridData(SWT.FILL, SWT.TOP, true, false);
		comboData.widthHint = VALUE_WIDTH;
		nationalityCombo.setLayoutData(comboData);
		nationalityCombo.setSelectionListener(this::onNationalityComboSelected);
	}

	/**
	 * Reacts to a picked country. The code is already in the top row, which is the value field, so only
	 * the tooltip and the row's editability follow: the {@link #FREE_TEXT_ROW} entry means "enter it
	 * yourself" and makes the row typeable, a picked code keeps it read-only.
	 *
	 * @param code the picked ICAO code, empty for the free-text row
	 */
	private void onNationalityComboSelected(String code) {
		updateNationalityTooltips(code);
		if (!editing || nationalityCombo == null || nationalityCombo.isDisposed()) {
			return;
		}
		boolean freeText = code == null || code.isBlank();
		nationalityCombo.setEditable(freeText);
		if (freeText) {
			nationalityCombo.getTextControl().setFocus();
		}
	}

	/** Sets the country name of the given code as tooltip on the dropdown and the value field. */
	private void updateNationalityTooltips(String code) {
		IcaoCountryList countries = icaoCountryList();
		String name = countries == null ? null : countries.getName(code);
		String tooltip = name == null || FREE_TEXT_ROW.equals(name) ? "" : name;
		if (nationalityCombo != null && !nationalityCombo.isDisposed()) {
			nationalityCombo.setToolTipText(tooltip.isEmpty() ? null : tooltip);
		}
		if (nationalityFieldIndex >= 0) {
			Text value = valueFields[nationalityFieldIndex];
			if (value != null && !value.isDisposed()) {
				value.setToolTipText(tooltip.isEmpty() ? null : tooltip);
			}
		}
	}

	/**
	 * The Nationality (DG10) dropdown: the list can only be opened while editing, and its top row (the
	 * value field) is typeable only for a value that is not one of the ICAO codes, i.e. free text.
	 */
	private void updateNationalityEditing(boolean editing) {
		if (nationalityCombo == null || nationalityCombo.isDisposed() || nationalityFieldIndex < 0) {
			return;
		}
		nationalityCombo.setPickerVisible(editing);
		nationalityCombo.setEditable(editing && !isPredefinedNationality(nationalityCombo.getSelectedCode()));
		updateNationalityTooltips(nationalityCombo.getSelectedCode());
	}

	/**
	 * @param value the shown Nationality (DG10) value
	 * @return whether it is one of the ICAO codes, which are picked from the list, not typed
	 */
	private boolean isPredefinedNationality(String value) {
		String candidate = value == null ? "" : value.trim();
		return !candidate.isEmpty() && nationalityCombo != null && !nationalityCombo.isDisposed()
				&& !nationalityCombo.getDescription(candidate).isEmpty();
	}

	/** Lazily loads the ICAO country codes/names from the mapping resource of the simulator bundle. */
	private IcaoCountryList icaoCountryList() {
		if (!icaoCountriesLoaded) {
			icaoCountriesLoaded = true;
			Bundle bundle = Platform.getBundle(ProfileSelection.DE_PERSOSIM_SIMULATOR_BUNDLE);
			if (bundle != null) {
				try (InputStream iso = openBundleEntry(bundle, "personalization/mappings/iso3166-1.json")) {
					if (iso != null) {
						icaoCountryList = new IcaoCountryList(iso);
					}
				} catch (IOException | RuntimeException e) {
					logException(e.getMessage(), e, LogLevel.WARN,
							new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				}
			}
		}
		return icaoCountryList;
	}

	/** Recomputes the dirty state after the place panel changed and re-layouts the content. */
	private void onPlaceChanged() {
		// In edit mode, keep the Municipality ID (DG18) in sync with the edited address (DG17).
		if (editing) {
			syncMunicipalityIdFromAddress();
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
		notifyChange();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/**
	 * Derives the Municipality ID (DG18) from the currently edited address (DG17) per BSI TR-03127 and
	 * writes it into the DG18 value field: the DG17 country code is looked up (ICAO code) in
	 * {@code iso3166-1.json}. For Germany ("D") with a ZIP found in {@code plz_ort_ags_mapping.json} the
	 * value is {@code 0276} + the AGS-derived digits, otherwise the country's {@code dg18CountryCode}
	 * padded with "0", always 14 digits. Does nothing if the country code is unknown.
	 */
	private void syncMunicipalityIdFromAddress() {
		if (municipalityFieldIndex < 0 || placePanel == null || placePanel.isDisposed()) {
			return;
		}
		CommunityIdMapper mapper = communityIdMapper();
		if (mapper == null) {
			return;
		}
		String dg18 = mapper.computeDg18Value(placePanel.getCountryCode(), placePanel.getZipCode());
		if (dg18 == null) {
			return; // unknown country: leave the field untouched
		}
		Text value = valueFields[municipalityFieldIndex];
		if (value != null && !value.isDisposed() && !dg18.equals(value.getText())) {
			// setText fires the field's modify listener (marks changed, validates, re-layouts).
			value.setText(dg18);
		}
	}

	/** Lazily builds the {@link CommunityIdMapper} from the mapping resources of the simulator bundle. */
	private CommunityIdMapper communityIdMapper() {
		if (!communityMapperLoaded) {
			communityMapperLoaded = true;
			Bundle bundle = Platform.getBundle(ProfileSelection.DE_PERSOSIM_SIMULATOR_BUNDLE);
			if (bundle != null) {
				try (InputStream iso = openBundleEntry(bundle, "personalization/mappings/iso3166-1.json");
						InputStream plz = openBundleEntry(bundle, "personalization/mappings/plz_ort_ags_mapping.json")) {
					if (iso != null && plz != null) {
						communityIdMapper = new CommunityIdMapper(iso, plz);
					}
				} catch (IOException | RuntimeException e) {
					logException(e.getMessage(), e, LogLevel.WARN,
							new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				}
			}
		}
		return communityIdMapper;
	}

	private static InputStream openBundleEntry(Bundle bundle, String path) throws IOException {
		URL url = bundle.getEntry(path);
		return url == null ? null : url.openStream();
	}

	/**
	 * Fills the fields with the data groups read from the given personalization.
	 * A {@code null} personalization clears all fields.
	 *
	 * @param perso the personalization to display, or {@code null}
	 */
	@Override
	public void update(Personalization perso) {
		if (perso == null) {
			clear();
			return;
		}
		currentPerso = perso;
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
		// The Address (DG17) panel is fed here, where the profile arrives: the fields are editable from
		// the start, so setEditing does not run after a profile is loaded.
		loadPlace(perso, dfApplEID);
		// The Nationality (DG10) tooltip always shows the country name, not the raw code.
		if (nationalityFieldIndex >= 0) {
			updateNationalityTooltips(valueFields[nationalityFieldIndex].getText().trim());
		}
		// Only a residence permit has DG19/DG20, and it shows both of them, including one the card does not
		// have, so a missing data group is visible in the panel. Which ones were present is remembered,
		// because saving keeps that state (writeBackResidencePermit).
		documentTypeBeforeChange = docTypeFieldIndex < 0 ? ""
				: valueFields[docTypeFieldIndex].getText().trim().toUpperCase();
		residencePermitShown = isResidencePermitType(documentTypeBeforeChange);
		rememberResidencePermitPresence();
		residencePermitStructureChanged = false;
		applyResidencePermitVisibility();
		// Every field is checked, the loaded values included, so the profile's content is judged right away.
		validateAllFields();
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/**
	 * Whether a document type is a residence permit, i.e. whether the card has DG19/DG20 at all. The three
	 * codes are the ones {@link #DOC_TYPES} describes as {@value #RESIDENCE_PERMIT_TYPE} (AR, AS, AF). A
	 * code the dropdown does not know is no residence permit.
	 *
	 * @param code the document type, e.g. {@code "AR"}
	 * @return whether that type carries the residence-permit data groups
	 */
	static boolean isResidencePermitType(String code) {
		if (code == null) {
			return false;
		}
		String trimmed = code.trim().toUpperCase();
		for (String[] docType : DOC_TYPES) {
			if (docType[0].equals(trimmed)) {
				return RESIDENCE_PERMIT_TYPE.equals(docType[1]);
			}
		}
		return false;
	}

	/**
	 * Shows or hides the residence-permit row. A hidden field is excluded from the layout, so the row takes
	 * no space at all for a card type that does not have those data groups.
	 */
	private void applyResidencePermitVisibility() {
		for (int index : new int[] { residencePermitIndexI, residencePermitIndexII }) {
			if (index < 0 || fieldGroups[index] == null || fieldGroups[index].isDisposed()) {
				continue;
			}
			Object data = fieldGroups[index].getLayoutData();
			if (data instanceof GridData gridData) {
				gridData.exclude = !residencePermitShown;
			}
			fieldGroups[index].setVisible(residencePermitShown);
		}
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/**
	 * Reacts to an edited document type (DG1): a card that becomes a residence permit gains the two empty
	 * data groups, one that stops being a residence permit loses them, the latter only after the user
	 * confirmed it, because their content is lost then. On "Cancel" the document type is reverted, so the
	 * two always agree.
	 *
	 * @param code the document type now in the field
	 */
	private void handleDocumentTypeChanged(String code) {
		if (updating || residencePermitIndexI < 0) {
			return;
		}
		String trimmed = code == null ? "" : code.trim().toUpperCase();
		if (trimmed.length() != DOC_TYPE_LENGTH) {
			return; // still being typed: a single character is no document type yet
		}
		boolean isPermit = isResidencePermitType(trimmed);
		if (isPermit == residencePermitShown) {
			documentTypeBeforeChange = trimmed;
			return;
		}
		if (isPermit) {
			// A residence permit shows them. Whether they are created is decided on saving, by what was
			// entered. An empty field leaves a data group the card does not have absent.
			setResidencePermitFields("", "");
		} else if (!wouldLoseResidencePermitData() || confirmResidencePermitRemoval(trimmed)) {
			setResidencePermitFields("", "");
		} else {
			restoreDocumentType();
			return;
		}
		residencePermitShown = isPermit;
		residencePermitStructureChanged = true;
		documentTypeBeforeChange = trimmed;
		applyResidencePermitVisibility();
		// The container's header marker and its Done button follow the new state.
		notifyChange();
	}

	/**
	 * Asks whether the two data groups may be removed. The question names the document type the card
	 * becomes when OK is pressed, by its code as it appears in the data group.
	 *
	 * @return whether removing the two data groups would lose anything: one of them is on the card or a
	 *         text was entered. Otherwise there is nothing to ask about.
	 */
	private boolean wouldLoseResidencePermitData() {
		int[] indices = { residencePermitIndexI, residencePermitIndexII };
		for (int position = 0; position < indices.length; position++) {
			int index = indices[position];
			if (residencePermitPresentOnLoad[position]) {
				return true;
			}
			if (index >= 0 && valueFields[index] != null && !valueFields[index].isDisposed()
					&& !valueFields[index].getText().trim().isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private boolean confirmResidencePermitRemoval(String newType) {
		return ThemedMessageDialog.openConfirm(getShell(), "Remove the residence permit data groups",
				"Only eAT profiles contain DG19 and DG20 (Residence permit I and II).\n\n"
						+ "Changing the document type to '" + newType
						+ "' removes both data groups together with their content.\n\n"
						+ "Remove them?");
	}

	/** Puts the document type back to the value it had before the change the user cancelled. */
	private void restoreDocumentType() {
		if (docTypeFieldIndex < 0 || valueFields[docTypeFieldIndex] == null
				|| valueFields[docTypeFieldIndex].isDisposed()) {
			return;
		}
		updating = true;
		try {
			valueFields[docTypeFieldIndex].setText(documentTypeBeforeChange);
			valueFields[docTypeFieldIndex].setSelection(documentTypeBeforeChange.length());
			if (docTypeCombo != null && !docTypeCombo.isDisposed()) {
				docTypeCombo.setSelectedCode(documentTypeBeforeChange);
				updateDocTypeComboTooltip();
			}
		} finally {
			updating = false;
		}
	}

	/** Sets both residence-permit fields without counting it as a user edit. */
	private void setResidencePermitFields(String textI, String textII) {
		updating = true;
		try {
			if (residencePermitIndexI >= 0) {
				setFieldValue(residencePermitIndexI, textI);
			}
			if (residencePermitIndexII >= 0) {
				setFieldValue(residencePermitIndexII, textII);
			}
		} finally {
			updating = false;
		}
	}

	/** Clears all value fields. */
	public void clear() {
		currentPerso = null;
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
		clearWarnings();
		residencePermitShown = false;
		residencePermitStructureChanged = false;
		rememberResidencePermitPresence(); // without a profile nothing is carried
		documentTypeBeforeChange = "";
		applyResidencePermitVisibility();
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Checks every field and shows the verdict, including for the loaded values. */
	private void validateAllFields() {
		for (int i = 0; i < valueFields.length; i++) {
			validateField(i);
		}
	}

	/** Drops the validation feedback of every field. Used when there is no profile to judge. */
	private void clearWarnings() {
		for (int i = 0; i < valueFields.length; i++) {
			clearWarning(i);
		}
	}

	/** Resets the dirty status and notifies the container (so it clears its header marker). */
	private void resetChangeStatus() {
		dirty = false;
		notifyChange();
	}

	/**
	 * Registers a callback invoked whenever this section's dirty state may have changed, so the
	 * enclosing {@link RetrievedDataPanel} can refresh its header's change marker.
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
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
	@Override
	public List<String> applyChangesToPerso() {
	    List<String> skipped = new ArrayList<>();
	    if (currentPerso == null) {
	        return skipped;
	    }

	    DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
	            HexString.toByteArray(DefaultPersonalization.AID_EID));

	    for (int i = 0; i < valueFields.length; i++) {
	        // Special handling for the place field
	        if (i == placeFieldIndex) {
	            if (placePanel != null && placePanel.isDirty() && !writeBackPlace(dfApplEID)) {
	                skipped.add(FIELDS[i][0].replace("\n", " "));
	            }
	        } else if (i == residencePermitIndexI || i == residencePermitIndexII) {
	            // Residence permit fields are handled separately
	            // Nothing to do here in this loop
	        } else if (valueFields[i] == null || valueFields[i].isDisposed()) {
	            // Skip if the field widget is not available or already disposed
	            // Nothing to do here
	        } else {
	            String current = valueFields[i].getText();

	            // Only process if the value has changed
	            if (!current.equals(originalValues[i]) && !writeBackField(i, current, dfApplEID)) {
	                    skipped.add(FIELDS[i][0].replace("\n", " "));
	                }

	        }
	    }

	    skipped.addAll(writeBackResidencePermit());

	    return skipped;
	}

	/**
	 * Writes the two residence-permit data groups, keeping the state each of them was read in. A terminal has
	 * to distinguish these states, and the field alone cannot show whether a data group is absent or present
	 * but empty:
	 * <ul>
	 * <li>absent and still empty: left absent, i.e. not created,</li>
	 * <li>present but empty: written empty again, so it stays present,</li>
	 * <li>absent or empty and a text was entered: created with that text,</li>
	 * <li>a card that is not a residence permit: both removed.</li>
	 * </ul>
	 * This cannot go through {@link #writeBackField(int, String, CardObjectIdentifier)}, which needs the
	 * elementary file to exist already.
	 *
	 * @return the labels of the data groups that could not be written, for the caller to report
	 */
	private List<String> writeBackResidencePermit() {
		List<String> skipped = new ArrayList<>();
		if (residencePermitIndexI < 0 || residencePermitIndexII < 0) {
			return skipped;
		}
		int[] indices = { residencePermitIndexI, residencePermitIndexII };
		for (int position = 0; position < RESIDENCE_PERMIT_DGS.length; position++) {
			int dgNumber = RESIDENCE_PERMIT_DGS[position];
			int index = indices[position];
			boolean present = PersonalizationHelper.hasResidencePermitDataGroup(currentPerso, dgNumber);
			boolean ok;
			if (!residencePermitShown) {
				ok = !present || PersonalizationHelper.removeResidencePermitDataGroup(currentPerso, dgNumber);
			} else {
				String text = valueFields[index].getText();
				if (keepsAbsent(position, text)) {
					continue; // absent and nothing entered, so it is not created
				}
				if (present && text.equals(originalValues[index])) {
					continue; // unchanged and already there
				}
				ok = PersonalizationHelper.setResidencePermitDataGroup(currentPerso, dgNumber, text);
			}
			if (!ok) {
				skipped.add(FIELDS[index][0].replace("\n", " "));
			}
		}
		return skipped;
	}

	/**
	 * @param position the residence-permit field, 0 for DG19 and 1 for DG20
	 * @param text     the text in the field
	 * @return whether the data group has to stay absent: it was not there when the profile was read and
	 *         nothing was entered. Only a text creates it. An empty field says nothing about whether the
	 *         card should have the data group at all.
	 */
	private boolean keepsAbsent(int position, String text) {
		return !residencePermitPresentOnLoad[position] && text.trim().isEmpty();
	}

	/** Remembers which of the two data groups the profile actually has. A save keeps that state. */
	private void rememberResidencePermitPresence() {
		for (int position = 0; position < RESIDENCE_PERMIT_DGS.length; position++) {
			residencePermitPresentOnLoad[position] = currentPerso != null && PersonalizationHelper
					.hasResidencePermitDataGroup(currentPerso, RESIDENCE_PERMIT_DGS[position]);
		}
		applyResidencePermitHints();
	}

	/**
	 * Marks the field itself when the card does not have this data group, so an empty field can be
	 * distinguished from a missing one. The panel shows both data groups for a residence permit.
	 */
	private void applyResidencePermitHints() {
		int[] indices = { residencePermitIndexI, residencePermitIndexII };
		for (int position = 0; position < indices.length; position++) {
			int index = indices[position];
			if (index < 0 || valueFields[index] == null || valueFields[index].isDisposed()) {
				continue;
			}
			String hint = residencePermitPresentOnLoad[position] ? null
					: "The card does not carry this data group (SELECT is answered with 6A82)."
							+ " Entering a text creates it. Left empty, it stays absent.";
			valueFields[index].setToolTipText(hint);
			if (fieldGroups[index] != null && !fieldGroups[index].isDisposed()) {
				fieldGroups[index].setToolTipText(hint);
			}
		}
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
			updateDateAuxObject(FIELDS[index][1], obj.toByteArray());
			return true;
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			return false;
		}
	}

	/**
	 * The card verifies the date of expiry and the date of birth against auxiliary data objects in the master
	 * file, not against DG3 and DG8. These objects therefore follow the data groups.
	 */
	private void updateDateAuxObject(String fid, byte[] dataGroupContent) throws AccessDeniedException {
		Oid oid = null;
		if (OrderedFileList.FID_DG3.equals(fid)) {
			oid = AuxOid.id_DateOfExpiry;
		} else if (OrderedFileList.FID_DG8.equals(fid)) {
			oid = AuxOid.id_DateOfBirth;
		}
		if (oid != null) {
			PersonalizationHelper.updateDateAuxObject(currentPerso, oid, dataGroupContent);
		}
	}

	/** Loads the Address (DG17) content of the given personalization into the place panel. */
	private void loadPlace(Personalization perso, CardObjectIdentifier dfParent) {
		if (placePanel == null || placePanel.isDisposed()) {
			return;
		}
		byte[] efContent = null;
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(OrderedFileList.FID_DG17)).getFileIdentifier(), dfParent);
			if (ef != null) {
				efContent = ef.getContent();
			}
		} catch (AccessDeniedException | RuntimeException e) {
			logException(e.getMessage(), e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		placePanel.load(efContent);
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
			byte[] efContent = placePanel.getContent();
			if (efContent == null) {
				return false;
			}
			ef.setContent(efContent);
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

	/** Restores every field to its last loaded value and clears all change markers (discards unsaved edits). */
	@Override
	public void revertChanges() {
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
		// The row goes back to the loaded document type, whatever the discarded edit did to it.
		documentTypeBeforeChange = docTypeFieldIndex < 0 ? ""
				: valueFields[docTypeFieldIndex].getText().trim().toUpperCase();
		residencePermitShown = currentPerso != null && isResidencePermitType(documentTypeBeforeChange);
		rememberResidencePermitPresence();
		residencePermitStructureChanged = false;
		applyResidencePermitVisibility();
		// The fields hold the loaded values again, so the verdict of the discarded edit is dropped and the
		// profile's own values are judged anew.
		validateAllFields();
		resetChangeStatus();
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Adopts the current field values as the new change baseline and clears all change markers. */
	@Override
	public void rebaseline() {
		for (int i = 0; i < valueFields.length; i++) {
			if (valueFields[i] != null && !valueFields[i].isDisposed()) {
				originalValues[i] = valueFields[i].getText();
			}
			if (fieldGroups[i] != null && !fieldGroups[i].isDisposed()) {
				fieldGroups[i].setText(groupTitle(FIELDS[i][0]));
			}
		}
		if (placePanel != null && !placePanel.isDisposed()) {
			placePanel.rebaseline();
		}
		residencePermitStructureChanged = false;
		// What was written is what a later save now has to keep: a data group created in this edit exists.
		rememberResidencePermitPresence();
		resetChangeStatus();
	}

	/**
	 * Toggles edit mode for this section: makes every value editable (and lighter) or read-only
	 * again. The Edit/Done button, the title and the edit-listener notification are owned by the
	 * enclosing {@link RetrievedDataPanel}.
	 */
	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		for (int i = 0; i < valueFields.length; i++) {
			Text value = valueFields[i];
			if (value != null && !value.isDisposed()) {
				value.setEditable(editing);
				ValidatedInput.applyFieldColours(value, editing);
			}
			// Without a profile there is nothing to judge yet (the fields are editable from the start, i.e.
			// before a profile is loaded). With one, every field is checked, loaded values included.
			if (currentPerso == null) {
				clearWarning(i);
			} else {
				validateField(i);
			}
		}
		updatePlaceEditing(editing);
		// The Municipality ID (DG18) file browse/save buttons only make sense while editing.
		setCellVisible(municipalityButtons, editing);
		// The Document Type (DG1) dropdown: its row is typeable and the list openable only in edit mode.
		updateDocTypeEditing(editing);
		// The Nationality (DG10) country dropdown (and the half-width value field) only in edit mode.
		updateNationalityEditing(editing);
		content.layout(true, true);
		refreshScrollMinSize();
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
			// Only with a profile at hand: this runs from the constructor too, where there is none yet
			// (loading from a null personalization would find no MasterFile). update() does the load.
			if (currentPerso != null) {
				DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
						HexString.toByteArray(DefaultPersonalization.AID_EID));
				loadPlace(currentPerso, dfApplEID);
			}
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

	/** Sets a single field's value (the change baseline) and its height. */
	private void setFieldValue(int index, String text) {
		Text value = valueFields[index];
		if (value == null || value.isDisposed()) {
			return;
		}
		value.setText(text);
		value.setToolTipText(text.isEmpty() ? null : text);
		originalValues[index] = text;
		if (fieldGroups[index] != null && !fieldGroups[index].isDisposed()) {
			fieldGroups[index].setText(groupTitle(FIELDS[index][0])); // clear any change marker
		}
		applyFieldHeight(index);
	}

	/**
	 * Marks (or unmarks) the field's header with a "*" depending on whether its value differs from
	 * the loaded one, recomputes the dirty status and notifies the container (so it keeps its header
	 * change marker in sync).
	 */
	private void markChanged(int index) {
		Group fieldGroup = fieldGroups[index];
		if (fieldGroup != null && !fieldGroup.isDisposed()) {
			boolean changed = !valueFields[index].getText().equals(originalValues[index]);
			fieldGroup.setText(groupTitle(FIELDS[index][0]) + (changed ? CHANGED_MARKER : ""));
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
		notifyChange();
	}

	/** @return {@code true} if at least one value has been changed since it was loaded. */
	@Override
	public boolean isDirty() {
		// Adding or removing the residence-permit data groups is a change of its own: their text may well
		// be empty on both sides, and it still has to be saved.
		return dirty || residencePermitStructureChanged;
	}

	/**
	 * Returns the value checker for a data-group field. Names (DG4 to DG7, DG13) and the Place
	 * of Birth (DG9) use {@link UpperCaseChecker} followed by a {@link Din91379Checker} for the datatype
	 * the XhD schema of BSI TR-03123 part 3 prescribes for that data group (A for the names, B for the
	 * rest), which warns about characters the norm does not permit. DG9 is validated as its {@code ", "}
	 * -joined place string as a whole. Dates (DG3, DG8) require a valid ICAO date, country codes
	 * (DG2, DG10) a valid ICAO string of allowed length, and the Document Type (DG1) a two-character
	 * ICAO string. The Municipality ID (DG18) is validated as the hex encoding of its octet string.
	 * The Address (DG17), a set of structured places with no single value field, is left unchecked
	 * ({@code null}) here and validated per sub-field inside {@link PlaceEditPanel} instead.
	 *
	 * @param fid the data group's file identifier (an {@code OrderedFileList.FID_DGnn} constant)
	 * @return the checker to apply, or {@code null} for no validation
	 */
	private ValueChecker createCheckerForFid(String fid) {
		if (OrderedFileList.FID_DG1.equals(fid)) {
			return new AndChecker(new LengthChecker(2, 2), new IcaoStringChecker());
		} else if (OrderedFileList.FID_DG2.equals(fid) || OrderedFileList.FID_DG10.equals(fid)) {
			return new AndChecker(new MultiLengthChecker(1, 3), new IcaoStringChecker());
		} else if (OrderedFileList.FID_DG3.equals(fid) || OrderedFileList.FID_DG8.equals(fid)) {
			return new AndChecker(new LengthChecker(8, 8), new IcaoDateChecker(true));
		} else if (OrderedFileList.FID_DG4.equals(fid) || OrderedFileList.FID_DG5.equals(fid)
				|| OrderedFileList.FID_DG13.equals(fid)) {
			// The name data groups: datatypeARestricted in the XhD schema
			return new AndChecker(new UpperCaseChecker(), new Din91379Checker(Din91379CharacterSet.A));
		} else if (OrderedFileList.FID_DG6.equals(fid) || OrderedFileList.FID_DG7.equals(fid)
				|| OrderedFileList.FID_DG9.equals(fid)) {
			// DG9 (Place of Birth, a GeneralPlace) is validated as its joined place string
			return new AndChecker(new UpperCaseChecker(), new Din91379Checker(Din91379CharacterSet.B));
		} else if (OrderedFileList.FID_DG18.equals(fid)) {
			return new HexChecker();
		} else if (OrderedFileList.FID_DG19.equals(fid) || OrderedFileList.FID_DG20.equals(fid)) {
			// Free text by TR-03110, but written in capitals on the card, so the uppercase rule applies,
			// though only where there is text: both data groups may well be empty (regularly so for the document
			// types AF and AS), and an empty one is a state of its own, not a mistake.
			return new OptionalChecker(new UpperCaseChecker());
		}
		return null; // DG17: set of structured places, no single value field to check
	}

	/**
	 * Runs the field's {@link ValueChecker} (if any) against its current value,
	 * highlighting the field and showing the reason on failure (red = error, yellow = warning).
	 *
	 * @return the field's {@link FieldCheckResult}; {@link FieldCheckResult#OK} when the field
	 *         has no checker or cannot be checked
	 */
	private FieldCheckResult validateField(int index) {
		Text value = valueFields[index];
		ValueChecker checker = checkers[index];
		if (value == null || value.isDisposed() || checker == null) {
			return FieldCheckResult.OK; // no validation configured for this field
		}
		FieldCheckResult result = checker.check(value.getText());
		ValidatedInput.showFinding(fieldWarnings[index], result.getReason(), result.getState());
		ValidatedInput.applyStateColours(value, result.getState());
		return result;
	}

	/** Validates every field and relayouts. Returns {@code false} if at least one is a warning or error. */
	@Override
	public boolean validate() {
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
		Text value = valueFields[index];
		if (value != null && !value.isDisposed()) {
			// Drop a red/yellow highlight together with the message.
			ValidatedInput.applyFieldColours(value, editing);
		}
		ValidatedInput.showFinding(fieldWarnings[index], "", null);
	}

	/** @return {@code true} if the field has a checker that currently reports an ERROR (red). */
	private boolean isFieldInError(int index) {
		Text value = valueFields[index];
		ValueChecker checker = checkers[index];
		if (value == null || value.isDisposed() || checker == null) {
			return false;
		}
		return checker.check(value.getText()).getState() == FieldCheckResult.State.ERROR;
	}

	/**
	 * Restores every field currently in error (red) to its loaded value, so that saving
	 * keeps the loaded value and drops the invalid entry. Warning (yellow) fields are left as
	 * entered. Runs with the modify listener suppressed. The red highlight is cleared when edit
	 * mode ends.
	 */
	@Override
	public void revertInvalidFields() {
		updating = true;
		try {
			for (int i = 0; i < valueFields.length; i++) {
				if (isFieldInError(i)) {
					setFieldValue(i, originalValues[i]);
					// Judge the restored (loaded) value and drop the verdict of the discarded entry.
					validateField(i);
				}
			}
		} finally {
			updating = false;
		}
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/**
	 * Sizes a field to fit its content, but never below {@link #MIN_VISIBLE_LINES} and never above
	 * {@link #MAX_VISIBLE_LINES} lines (taller content scrolls within the field).
	 */
	private void applyFieldHeight(int index) {
		Text value = valueFields[index];
		if (value == null || value.isDisposed() || index == docTypeFieldIndex || index == nationalityFieldIndex) {
			// Document Type (DG1) and Nationality (DG10) are the dropdowns' single-line rows: no growing
			// height to apply.
			return;
		}
		int natural = value.computeSize(VALUE_WIDTH, SWT.DEFAULT).y;
		int maxHeight = linesHeight(value, MAX_VISIBLE_LINES);
		((GridData) value.getLayoutData()).heightHint = Math.max(linesHeight(value, MIN_VISIBLE_LINES),
				Math.min(natural, maxHeight));
		// Show the vertical scrollbar only when the content is taller than the capped field height.
		ScrollBar verticalBar = value.getVerticalBar();
		if (verticalBar != null) {
			verticalBar.setVisible(natural > maxHeight);
		}
	}

	/**
	 * @return the height that fits the given number of lines of the value's font.
	 */
	private int linesHeight(Text value, int lines) {
		GC gc = new GC(value);
		int lineHeight = gc.getFontMetrics().getHeight();
		gc.dispose();
		return lineHeight * lines + 10;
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
			dgContent = readableValue(TlvDataObjectFactory.createTLVDataObject(ef.getContent()));
		} catch (AccessDeniedException e) {
			// Once the profile is loaded into the running simulator, its object tree leaves the
			// personalization life-cycle phase and enforces the files' reading conditions: a protected
			// data group (e.g. one requiring Terminal Authentication) can then no longer be read just to
			// display it. That is expected here and not an error. The field stays empty.
			BasicLogger.log("Data group " + fidAsString + " is not readable for display: " + e.getMessage(),
					LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		} catch (RuntimeException e) {
			// A data group whose content is no valid TLV (any profile may be loaded here) must not abort
			// the whole load and leave every other field empty: show its bytes and carry on.
			logException("Data group " + fidAsString + " could not be decoded for display", e, LogLevel.WARN,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			dgContent = rawContentOf(perso, fidAsString, dfParent);
		}
		return dgContent;
	}

	/**
	 * @return the hex encoding of a data group's raw content, used when it cannot be decoded as TLV, or
	 *         {@code null} if even that fails
	 */
	@SuppressWarnings("java:S1166") // null is the documented result when the content cannot be read
	private String rawContentOf(Personalization perso, String fidAsString, CardObjectIdentifier dfParent) {
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(fidAsString)).getFileIdentifier(), dfParent);
			return ef == null ? null : HexString.encode(ef.getContent());
		} catch (AccessDeniedException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * The text a data group is shown with where it is not edited: the strings of all its primitive parts
	 * (nested ones included), separated by {@value #VALUE_SEPARATOR}. The read-only Retrieved Data of the
	 * Simulation page shows it, and the value field of a data group holds it outside edit mode.
	 * <p>
	 * An empty part contributes nothing, not even its separator: a data group whose parts
	 * are all empty therefore reads as empty, not as a row of commas. {@code ProfileSP07} needs this, and it
	 * keeps the two views of DG17 consistent: the structured {@link PlaceEditPanel} of the Profile Selection
	 * page shows such a place as an empty free text, so the Simulation page must not show {@code ", , , ,"}
	 * for the same card.
	 *
	 * @param data the data group's content as TLV
	 * @return the readable text, never {@code null}
	 */
	static String readableValue(TlvDataObject data) {
		StringJoiner joiner = new StringJoiner(VALUE_SEPARATOR);
		extractPrimitiveStrings(joiner, data);
		return joiner.toString();
	}

	private static void extractPrimitiveStrings(StringJoiner joiner, TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitiveData) {
			String value = getStringFromTlv(primitiveData);
			if (!value.isEmpty()) {
				joiner.add(value);
			}
		} else if (data instanceof ConstructedTlvDataObject constructedData) {
			for (TlvDataObject current : constructedData.getTlvDataObjectContainer().getTlvObjects()) {
				extractPrimitiveStrings(joiner, current);
			}
		}
	}

	private static String getStringFromTlv(PrimitiveTlvDataObject tlv) {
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

	private static String bytesToHex(byte[] bytes) {
	    StringBuilder sb = new StringBuilder(bytes.length * 2);
	    for (byte b : bytes) {
	        sb.append(String.format("%02X", b));
	    }
	    return sb.toString();
	}
}
