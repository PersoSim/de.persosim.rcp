package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import java.util.stream.Stream;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.simulator.CommandParser;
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

class ProfileMetadata {
	private final String absolutePath;
	private final String filePath;
	private final String fileName;
	private final boolean withOverlayProfile;

	private DefaultPersonalization perso;

	public ProfileMetadata(String absolutePath, boolean withOverlayProfile) {
		this.absolutePath = absolutePath;
		int lastSepPos = absolutePath.lastIndexOf("/");
		filePath = absolutePath.substring(0, lastSepPos);
		fileName = absolutePath.substring(lastSepPos + 1, absolutePath.length());
		this.withOverlayProfile = withOverlayProfile;
	}

	public String getAbsolutePath() {
		return absolutePath;
	}

	public String getFilePath() {
		return filePath;
	}

	public String getFileName() {
		return fileName;
	}

	public DefaultPersonalization getPerso() {
		return loadPerso(true);
	}

	private DefaultPersonalization loadPerso(boolean haveToReload) {
		if (haveToReload || perso == null) {
			try {
				perso = (DefaultPersonalization) CommandParser.getPerso(absolutePath, withOverlayProfile);
			} catch (Exception ex) {
				logException(ex.getMessage(), ex, LogLevel.ERROR,
						new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
				perso = null;
			}
		}
		return perso;
	}
}

public class ProfileSelection extends Composite {

	public static final String DE_PERSOSIM_SIMULATOR_BUNDLE = "de.persosim.simulator";
	public static final String PERSO_PATH = "personalization/profiles/";

	private static final int INPUT_WIDTH = 240;

	private Combo profileCombo;
	private Text profileFile;

	private Button predefinedPersoTemplate;
	private Button persoFromFile;
	private Button persoEditor;

	private final ProcessWizard wizard;

	private List<ProfileMetadata> profileMetadataList = new ArrayList<>();

	/** The personalization of the currently selected profile, or {@code null} if none is selected. */
	private DefaultPersonalization selectedPerso;

	private Label lblFamilyNameValue;
	private Label lblBirthNameValue;
	private Label lblGivenNamesValue;
	private Label lblAcademicTitleValue;
	private Label lblBirthDateValue;
	private Label lblPlaceOfBirthValue;
	private Label lblAddressValue;
	private Label lblDocumentTypeValue;
	private Label lblNationalityValue;
	private Label lblNomDePlumeValue;
	private Label lblIssuingStateValue;
	private Label lblValidUntilValue;
	private Composite rightComposite;

	/** Controls the blinking red highlight border around the "Selected File" field. */
	private boolean blinkBorderVisible;

	public ProfileSelection(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		setLayout(new GridLayout(1, false));

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = 100;
		topLayout.marginWidth = 20;
		topLayout.marginHeight = 20;
		topComposite.setLayout(topLayout);

		createLeftArea(topComposite);
		createRightArea(topComposite);

		Composite bottomComposite = new Composite(this, SWT.NONE);
		bottomComposite.setLayoutData(new GridData(SWT.END, SWT.TOP, true, false));
	}

	public void init() {
		String selected = profileCombo.getText().trim();
		if (!selected.isEmpty()) {
			onProfileSelected(selected);
		} else {
			wizard.setProfileSelection(null); // no profile available/selected
			clearRightArea();
		}
	}

	private void populateProfileList() {
		try {
			Bundle plugin = Platform.getBundle(DE_PERSOSIM_SIMULATOR_BUNDLE);
			URL url = plugin.getEntry(PERSO_PATH);
			URL resolvedUrl = FileLocator.resolve(url);

			File folder = new File(resolvedUrl.getFile());

			if (folder.isDirectory()) {
				profileMetadataList = populateProfileList(folder);
			}
		} catch (IOException e) {
			e.printStackTrace();
		}
	}

	private List<ProfileMetadata> populateProfileList(File folder) {
		if (!folder.isDirectory()) {
			throw new IllegalArgumentException("provided File object must be a folder");
		}
		List<ProfileMetadata> profileList = new ArrayList<>();
		Path startPath = Paths.get(folder.getAbsolutePath());
		try (Stream<Path> stream = Files.walk(startPath)) {
			profileList = stream.filter(Files::isRegularFile) // files only
					.map(path -> new ProfileMetadata(path.toAbsolutePath().toString().trim().replace("\\", "/"), true))
					.toList();
		} catch (IOException e) {
			e.printStackTrace();
		}
		return profileList;
	}

	private void createLeftArea(Composite parent) {
		Composite leftComposite = new Composite(parent, SWT.BORDER);
		GridData leftData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		leftData.widthHint = 300;
		leftComposite.setLayoutData(leftData);
		leftComposite.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "leftPanel");

		GridLayout leftLayout = new GridLayout(1, false);
		leftLayout.verticalSpacing = 10;
		leftLayout.marginWidth = 15;
		leftLayout.marginHeight = 15;
		leftComposite.setLayout(leftLayout);

		predefinedPersoTemplate = new Button(leftComposite, SWT.RADIO);
		predefinedPersoTemplate.setText("Predefined Perso Template");
		predefinedPersoTemplate.setToolTipText("Use a predefined personalization template");
		predefinedPersoTemplate.setSelection(true);
		predefinedPersoTemplate.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			if (predefinedPersoTemplate.getSelection()) {
				String selected = profileCombo.getText().trim();
				if (!selected.isEmpty()) {
					onProfileSelected(selected);
				} else {
					// Predefined template chosen but nothing selected in the dropdown.
					wizard.setProfileSelection(null);
					clearRightArea();
				}
			}
		}));

		Label lblSelectTheProfile = new Label(leftComposite, SWT.NONE);
		lblSelectTheProfile.setText("Select the profile:");
		lblSelectTheProfile.setToolTipText("Choose a personalization profile from the list");

		populateProfileList();

		profileCombo = new Combo(leftComposite, SWT.DROP_DOWN | SWT.READ_ONLY);
		profileCombo.setItems(profileMetadataList.stream().map(p -> p.getFileName()).toArray(String[]::new));
		if (profileMetadataList.size() > 1) {
			profileCombo.select(1);
		} else if (!profileMetadataList.isEmpty()) {
			profileCombo.select(0);
		}
		GridData comboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		comboData.widthHint = INPUT_WIDTH;
		profileCombo.setLayoutData(comboData);
		profileCombo.setToolTipText("Available profiles: "
				+ String.join(", ", profileMetadataList.stream().map(ProfileMetadata::getFileName).toList()));
		profileCombo.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			String selected = profileCombo.getText().trim();
			if (!selected.isEmpty()) {
				onProfileSelected(selected);
			}
		}));

		persoFromFile = new Button(leftComposite, SWT.RADIO);
		persoFromFile.setText("Perso from file ");
		persoFromFile.setToolTipText("Load a personalization profile from disk (open file dialog)");
		persoFromFile.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				if (persoFromFile.getSelection()) {
					onProfileFileSelected();
				}
			}
		});

		persoEditor = new Button(leftComposite, SWT.RADIO);
		persoEditor.setText("PersoSim Editor");
		persoEditor.setToolTipText("Edit a personalization interactively in the PersoSim Editor");
		persoEditor.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				onProfileEditorSelected();
			}
		});

		Label lblSelectedFile = new Label(leftComposite, SWT.NONE);
		lblSelectedFile.setText("Selected File:");
		lblSelectedFile.setToolTipText("The currently selected profile file");
		GridData fileLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileLabelData.verticalIndent = 12;
		lblSelectedFile.setLayoutData(fileLabelData);

		profileFile = new Text(leftComposite, SWT.BORDER);
		GridData fileTextData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileTextData.widthHint = INPUT_WIDTH;
		profileFile.setLayoutData(fileTextData);
		setProfileFileText(ProcessWizard.NO_PROFILE_SELECTED);

		// Draws the (blinking) red highlight border around the "Selected File" field.
		profileFile.getParent().addPaintListener(e -> {
			if (blinkBorderVisible && !profileFile.isDisposed()) {
				var bounds = profileFile.getBounds();
				e.gc.setForeground(profileFile.getDisplay().getSystemColor(SWT.COLOR_RED));
				e.gc.setLineWidth(2);
				e.gc.drawRectangle(bounds.x - 2, bounds.y - 2, bounds.width + 3, bounds.height + 3);
			}
		});
	}

	/**
	 * Sets the "Selected File" field text and tooltip, rendering it in red whenever
	 * it shows {@link ProcessWizard#NO_PROFILE_SELECTED}, and in the default colour
	 * otherwise.
	 */
	private void setProfileFileText(String text) {
		profileFile.setText(text);
		profileFile.setToolTipText(text);
		boolean noProfile = ProcessWizard.NO_PROFILE_SELECTED.equals(text);
		profileFile.setForeground(noProfile ? profileFile.getDisplay().getSystemColor(SWT.COLOR_RED) : null);
	}

	/**
	 * Blinks a red border around the "Selected File" field three times to draw the
	 * user's attention to the missing profile selection.
	 */
	public void blinkSelectedFile() {
		if (profileFile == null || profileFile.isDisposed()) {
			return;
		}
		var parent = profileFile.getParent();
		var display = profileFile.getDisplay();
		int phases = 6; // 3 blinks = 3x on + 3x off
		int interval = 250;
		for (int i = 0; i < phases; i++) {
			boolean visible = (i % 2 == 0);
			display.timerExec(i * interval, () -> {
				if (parent.isDisposed() || profileFile.isDisposed()) {
					return;
				}
				blinkBorderVisible = visible;
				parent.redraw();
				parent.update();
			});
		}
		// Make sure the border ends up hidden.
		display.timerExec(phases * interval, () -> {
			if (!parent.isDisposed()) {
				blinkBorderVisible = false;
				parent.redraw();
				parent.update();
			}
		});
	}

	/**
	 * Clears all "Retrieved Data" value fields. Used whenever no profile/file is
	 * selected so the displayed data never gets out of sync with the selection.
	 */
	/**
	 * @return the personalization of the currently selected profile, or
	 *         {@code null} if no (valid) profile is selected.
	 */
	public DefaultPersonalization getSelectedPerso() {
		return selectedPerso;
	}

	private void clearRightArea() {
		selectedPerso = null;
		Label[] valueLabels = { lblFamilyNameValue, lblBirthNameValue, lblGivenNamesValue, lblAcademicTitleValue,
				lblBirthDateValue, lblPlaceOfBirthValue, lblAddressValue, lblDocumentTypeValue, lblNationalityValue,
				lblNomDePlumeValue, lblIssuingStateValue, lblValidUntilValue };
		for (Label valueLabel : valueLabels) {
			if (valueLabel != null && !valueLabel.isDisposed()) {
				valueLabel.setText("");
				valueLabel.setToolTipText(null);
			}
		}
		if (rightComposite != null && !rightComposite.isDisposed()) {
			rightComposite.layout(true, true);
		}
	}

	private void updateRightArea(DefaultPersonalization perso) {
		if (perso == null) {
			clearRightArea();
			return;
		}
		selectedPerso = perso;

		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));

		String familyName = getDatagroupContent(perso, OrderedFileList.FID_DG5, dfApplEID);
		String birthName = getDatagroupContent(perso, OrderedFileList.FID_DG13, dfApplEID);
		String givenNames = getDatagroupContent(perso, OrderedFileList.FID_DG4, dfApplEID);
		String academicTitle = getDatagroupContent(perso, OrderedFileList.FID_DG7, dfApplEID);
		String birthDate = getDatagroupContent(perso, OrderedFileList.FID_DG8, dfApplEID);
		String placeOfBirth = getDatagroupContent(perso, OrderedFileList.FID_DG9, dfApplEID);
		String address = getDatagroupContent(perso, OrderedFileList.FID_DG17, dfApplEID);
		String documentType = getDatagroupContent(perso, OrderedFileList.FID_DG1, dfApplEID);
		String nationality = getDatagroupContent(perso, OrderedFileList.FID_DG10, dfApplEID);
		String nomDePlume = getDatagroupContent(perso, OrderedFileList.FID_DG6, dfApplEID);
		String issuingEntity = getDatagroupContent(perso, OrderedFileList.FID_DG2, dfApplEID);
		String validityPeriod = getDatagroupContent(perso, OrderedFileList.FID_DG3, dfApplEID);

		lblFamilyNameValue.setText(extractValueOrDefault(familyName, "---"));
		lblFamilyNameValue.setToolTipText(extractValueOrDefault(familyName, "---"));

		lblBirthNameValue.setText(extractValueOrDefault(birthName, "---"));
		lblBirthNameValue.setToolTipText(extractValueOrDefault(birthName, "---"));

		lblGivenNamesValue.setText(extractValueOrDefault(givenNames, "---"));
		lblGivenNamesValue.setToolTipText(extractValueOrDefault(givenNames, "---"));

		lblAcademicTitleValue.setText(extractValueOrDefault(academicTitle, "---"));
		lblAcademicTitleValue.setToolTipText(extractValueOrDefault(academicTitle, "---"));

		lblBirthDateValue.setText(extractValueOrDefault(birthDate, "---"));
		lblBirthDateValue.setToolTipText(extractValueOrDefault(birthDate, "---"));

		lblPlaceOfBirthValue.setText(extractValueOrDefault(placeOfBirth, "---"));
		lblPlaceOfBirthValue.setToolTipText(extractValueOrDefault(placeOfBirth, "---"));

		lblAddressValue.setText(extractValueOrDefault(address, "---"));
		lblAddressValue.setToolTipText(extractValueOrDefault(address, "---"));

		lblDocumentTypeValue.setText(extractValueOrDefault(documentType, "---"));
		lblDocumentTypeValue.setToolTipText(extractValueOrDefault(documentType, "---"));

		lblNationalityValue.setText(extractValueOrDefault(nationality, "---"));
		lblNationalityValue.setToolTipText(extractValueOrDefault(nationality, "---"));

		lblNomDePlumeValue.setText(extractValueOrDefault(nomDePlume, "---"));
		lblNomDePlumeValue.setToolTipText(extractValueOrDefault(nomDePlume, "---"));

		lblIssuingStateValue.setText(extractValueOrDefault(issuingEntity, "---"));
		lblIssuingStateValue.setToolTipText(extractValueOrDefault(issuingEntity, "---"));

		lblValidUntilValue.setText(extractValueOrDefault(validityPeriod, "---"));
		lblValidUntilValue.setToolTipText(extractValueOrDefault(validityPeriod, "---"));

		rightComposite.layout(true, true);
		redraw();
	}

	private String extractValueOrDefault(String value, String defaultValue) {
		return value == null || value.isBlank() ? defaultValue : value;
	}

	private void createRightArea(Composite parent) {
		rightComposite = new Composite(parent, SWT.BORDER);
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, false, false);
		rightData.widthHint = 560;
		rightData.heightHint = 350;
		rightData.minimumHeight = 350;
		rightComposite.setLayoutData(rightData);
		rightComposite.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout rightLayout = new GridLayout(3, true);
		rightLayout.horizontalSpacing = 20;
		rightLayout.verticalSpacing = 18;
		rightLayout.marginWidth = 10;
		rightLayout.marginHeight = 12;
		rightComposite.setLayout(rightLayout);

		Label headerTable = new Label(rightComposite, SWT.NONE);
		headerTable.setText("Retrieved Data");
		headerTable.setToolTipText("Displayed data read from the selected personalization profile");
		headerTable.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");

		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerData.horizontalSpan = 3;
		headerTable.setLayoutData(headerData);

		// Use some sample values
		lblFamilyNameValue = createFieldBlock(rightComposite, "Family Name", "MUSTERMANN");
		lblBirthNameValue = createFieldBlock(rightComposite, "Birth Name", "GABLER");
		lblGivenNamesValue = createFieldBlock(rightComposite, "Given Name(s)", "ERIKA");

		lblAcademicTitleValue = createFieldBlock(rightComposite, "Academic Title", "---");
		lblBirthDateValue = createFieldBlock(rightComposite, "Date of Birth", "12.08.1984");
		lblPlaceOfBirthValue = createFieldBlock(rightComposite, "Place of Birth", "BERLIN");

		lblAddressValue = createFieldBlock(rightComposite, "Address", "HEIDESTRAßE 17\n51147 KÖLN\nD");
		lblDocumentTypeValue = createFieldBlock(rightComposite, "Document Type", "ID");
		lblNationalityValue = createFieldBlock(rightComposite, "Nationality", "D");

		lblNomDePlumeValue = createFieldBlock(rightComposite, "Religious/\nArtistic Name", "---");
		lblIssuingStateValue = createFieldBlock(rightComposite, "Issuing Country", "D");
		lblValidUntilValue = createFieldBlock(rightComposite, "Valid until", "30.06.2035");
	}

	private Label createFieldBlock(Composite parent, String labelText, String valueText) {
		Composite fieldComposite = new Composite(parent, SWT.NONE);
		GridData fieldData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		fieldData.widthHint = 180;
		fieldComposite.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 0;
		fieldLayout.marginHeight = 0;
		fieldLayout.verticalSpacing = 12;
		fieldComposite.setLayout(fieldLayout);

		Label lbl = new Label(fieldComposite, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
		lbl.setToolTipText(labelText); // tooltip for header

		Label value = new Label(fieldComposite, SWT.WRAP);
		value.setText(valueText);
		value.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");

		GridData valueData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		valueData.widthHint = 140;
		valueData.minimumWidth = 140;

		value.setLayoutData(valueData);

		value.setToolTipText(valueText); // tooltip for value (full text / multiline)
		return value;
	}

	private void onProfileSelected(String profileName) {
		// Selecting a profile from the dropdown implies the "Predefined Perso
		// Template" source. Switch the radio group accordingly (SWT does not
		// deselect sibling radios on programmatic setSelection, so do it manually).
		predefinedPersoTemplate.setSelection(true);
		persoFromFile.setSelection(false);
		persoEditor.setSelection(false);

		wizard.setProfileSelection(profileName);
		if (profileFile != null) {
			String absolutePath = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
					.map(ProfileMetadata::getAbsolutePath).findFirst().orElse("");
			setProfileFileText(absolutePath); // full path in tooltip
		}

		ProfileMetadata metadata = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
				.findFirst().orElse(null);
		if (metadata == null) {
			return;
		}

		DefaultPersonalization perso = metadata.getPerso();
		if (perso == null) {
			MessageDialog.openWarning(getShell(), "Invalid profile", "Invalid profile '" + metadata.getAbsolutePath()
					+ "' could not be loaded.\n\nPlease load a valid profile!");
			handleNoProfileSelected();
		}
		updateRightArea(perso);
	}

	private void handleNoProfileSelected() {
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		wizard.setProfileSelection(null);
		setProfileFileText(ProcessWizard.NO_PROFILE_SELECTED);
		clearRightArea();
	}

	public String getDatagroupContent(Personalization perso, String fidAsString, CardObjectIdentifier dfParent) {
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
		if (tlv.getTlvTag().equals(TlvConstants.TAG_IA5_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_PRINTABLE_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_NUMERIC_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.US_ASCII);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_UTF8_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.UTF_8);
		}
		return new String(tlv.getValueField());
	}

	private void onProfileFileSelected() {
		FileDialog fileDialog = new FileDialog(getShell(), SWT.OPEN);
		fileDialog.setText("Select a profile file");
		fileDialog.setFilterExtensions(new String[] { "*.perso", "*.*" });
		fileDialog.setFilterNames(new String[] { "Perso files (*.perso)", "All files (*.*)" });

		String filePath = fileDialog.open();
		if (filePath != null && !filePath.trim().isEmpty()) {
			profileCombo.clearSelection();
			profileCombo.deselectAll();
			ProfileMetadata metadata = new ProfileMetadata(filePath.trim().replace("\\", "/"), false);
			wizard.setProfileSelection(metadata.getFileName());
			setProfileFileText(filePath); // tooltip = full path
			// Keep the Retrieved Data in sync with the chosen file.
			DefaultPersonalization perso = metadata.getPerso();
			if (perso == null) {
				MessageDialog.openWarning(getShell(), "Invalid profile", "Invalid profile '"
						+ metadata.getAbsolutePath() + "' could not be loaded.\n\nPlease load a valid profile!");
				handleNoProfileSelected();
			}
			updateRightArea(perso);
		} else {
			// File dialog cancelled with no file chosen: no profile is selected.
			handleNoProfileSelected();
		}
	}

	private void onProfileEditorSelected() {
		wizard.setProfileSelection(ProcessWizard.PERSO_SIM_EDITOR);
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		setProfileFileText(ProcessWizard.PERSO_SIM_EDITOR);
		clearRightArea(); // no file loaded in editor mode
	}
}