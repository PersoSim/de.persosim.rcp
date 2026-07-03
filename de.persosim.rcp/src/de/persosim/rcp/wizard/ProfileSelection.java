package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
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
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.simulator.CommandParser;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.PersonalizationFactory;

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

	/** {@code true} while the Retrieved Data is being edited (Start Simulation stays disabled then). */
	private boolean editingActive;

	private RetrievedDataPanel retrievedData;
	private Composite leftComposite;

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
		leftComposite = new Composite(parent, SWT.BORDER);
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
		// Never editable: it is a display-only field. It stays enabled (see
		// setProfileSelectionEnabled) so the full path is always visible on hover.
		profileFile.setEditable(false);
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
	 * @return the personalization of the currently selected profile, or
	 *         {@code null} if no (valid) profile is selected.
	 */
	public DefaultPersonalization getSelectedPerso() {
		return selectedPerso;
	}

	/**
	 * Clears the "Retrieved Data" panel. Used whenever no profile/file is selected
	 * so the displayed data never gets out of sync with the selection.
	 */
	private void clearRightArea() {
		selectedPerso = null;
		retrievedData.clear();
		updateStartSimulationEnabled();
	}

	private void updateRightArea(DefaultPersonalization perso) {
		if (perso == null) {
			clearRightArea();
			return;
		}
		selectedPerso = perso;
		retrievedData.update(perso);
		redraw();
		updateStartSimulationEnabled();
	}

	/**
	 * Enables the "Start Simulation" button only when a profile is selected and the
	 * Retrieved Data is not being edited, and disables (greys out) it otherwise.
	 */
	private void updateStartSimulationEnabled() {
		wizard.setStartSimulationEnabled(selectedPerso != null && !editingActive);
	}

	private void createRightArea(Composite parent) {
		retrievedData = new RetrievedDataPanel(parent, true);
		// Grab the remaining horizontal space so the panel's right edge lines up with
		// the right side of the Info button in the header above (both use margin 20).
		// Use minimumWidth (not widthHint) as the floor so grabbing can expand it.
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, true, false);
		rightData.minimumWidth = 560; // floor width; grabs the rest
		rightData.heightHint = 350;
		rightData.minimumHeight = 350;
		retrievedData.setLayoutData(rightData);
		// While the Retrieved Data is being edited, the profile must not be changed and
		// the simulation must not be started.
		retrievedData.setEditListener(editing -> {
			editingActive = editing;
			setProfileSelectionEnabled(!editing);
			updateStartSimulationEnabled();
		});
		// When the user confirms saving on "Done", write the profile to the chosen file.
		retrievedData.setSaveHandler(this::saveSelectedPersoTo);
	}

	/**
	 * Serializes the currently selected personalization to the given file. Invoked when
	 * the user confirms saving the edited Retrieved Data via the panel's "Done" button.
	 *
	 * @param targetPath the file path chosen in the save dialog
	 */
	private void saveSelectedPersoTo(String targetPath) {
		if (selectedPerso == null) {
			MessageDialog.openWarning(getShell(), "Nothing to save", "No profile is currently selected.");
			return;
		}
		try {
			PersonalizationFactory.marshal(selectedPerso, targetPath);
		} catch (Exception ex) {
			logException(ex.getMessage(), ex, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			MessageDialog.openError(getShell(), "Save failed",
					"Could not save the profile to '" + targetPath + "':\n" + ex.getMessage());
		}
	}

	/**
	 * Enables or disables the profile-selection controls in the left area, to lock the profile while
	 * the Retrieved Data is edited. The "Selected File" field stays enabled so its hover tooltip (full
	 * path) keeps working.
	 */
	private void setProfileSelectionEnabled(boolean enabled) {
		if (leftComposite == null || leftComposite.isDisposed()) {
			return;
		}
		for (Control child : leftComposite.getChildren()) {
			if (child == profileFile) {
				continue; // keep enabled so the full-path tooltip still shows on hover
			}
			child.setEnabled(enabled);
		}
	}

	private void onProfileSelected(String profileName) {
		// Selecting a profile from the dropdown implies the "Predefined Perso
		// Template" source. Switch the radio group accordingly (SWT does not
		// deselect sibling radios on programmatic setSelection, so do it manually).
		predefinedPersoTemplate.setSelection(true);
		persoFromFile.setSelection(false);
		persoEditor.setSelection(false);

		wizard.setProfileSelection(profileName);
		retrievedData.setProfileName(profileName);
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
		retrievedData.setProfileName(null);
		setProfileFileText(ProcessWizard.NO_PROFILE_SELECTED);
		clearRightArea();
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
			retrievedData.setProfileName(metadata.getFileName());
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
		retrievedData.setProfileName(ProcessWizard.PERSO_SIM_EDITOR);
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		setProfileFileText(ProcessWizard.PERSO_SIM_EDITOR);
		clearRightArea(); // no file loaded in editor mode
	}
}