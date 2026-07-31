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
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.rcp.dialogs.PersoSimFileDialog;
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

	/** Predefined profiles whose file name starts with this prefix are offered under the "UB" template. */
	private static final String UB_PROFILE_PREFIX = "ProfileUB";

	private static final int INPUT_WIDTH = 240;

	/** Slack (caret/border) before the "Selected File" text counts as too long for its field. */
	private static final int PROFILE_FILE_SCROLL_MARGIN = 4;

	private Combo profileCombo;
	private Text profileFile;

	/** Predefined non-UB profile file names, offered by the single dropdown while the default radio is active. */
	private String[] nonUbProfiles = new String[0];
	/** Predefined UB profile file names, offered by the single dropdown while the UB radio is active. */
	private String[] ubProfiles = new String[0];

	private Button predefinedPersoTemplate;
	private Button predefinedUbPersoTemplate;
	private Button persoFromFile;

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
		// No horizontal margin of its own (the GridLayout default is 5): the content then lines up exactly
		// with the grey boxes above/below, whose inset comes from the wizard's own margin. The vertical
		// margin stays at the default, so the spacing above/below is unchanged.
		GridLayout pageLayout = new GridLayout(1, false);
		pageLayout.marginWidth = 0;
		setLayout(pageLayout);

		Composite topComposite = new Composite(this, SWT.NONE);
		// Grabs the vertical space too, so the Retrieved Data area can stretch to the bottom.
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = ProcessWizard.LEFT_AREA_SPACING;
		topLayout.marginWidth = ProcessWizard.PAGE_MARGIN_WIDTH;
		topLayout.marginHeight = ProcessWizard.PAGE_MARGIN_HEIGHT;
		topComposite.setLayout(topLayout);

		createLeftArea(topComposite);
		createRightArea(topComposite);

		// An empty filler row below the content. It has no children, and an empty Composite is 64x64 by
		// default, so its height is pinned to 0. Otherwise it would take space from the content area.
		Composite bottomComposite = new Composite(this, SWT.NONE);
		GridData bottomData = new GridData(SWT.END, SWT.TOP, true, false);
		bottomData.heightHint = 0;
		bottomComposite.setLayoutData(bottomData);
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
		leftData.widthHint = ProcessWizard.LEFT_AREA_WIDTH;
		leftComposite.setLayoutData(leftData);
		leftComposite.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "leftPanel");

		GridLayout leftLayout = new GridLayout(1, false);
		leftLayout.verticalSpacing = 10;
		leftLayout.marginWidth = 15;
		leftLayout.marginHeight = 15;
		leftComposite.setLayout(leftLayout);

		populateProfileList();

		// Split the predefined profiles into the default and the "UB" set. The active radio decides which
		// set the single dropdown below offers.
		nonUbProfiles = profileMetadataList.stream().map(ProfileMetadata::getFileName)
				.filter(name -> !name.startsWith(UB_PROFILE_PREFIX)).toArray(String[]::new);
		ubProfiles = profileMetadataList.stream().map(ProfileMetadata::getFileName)
				.filter(name -> name.startsWith(UB_PROFILE_PREFIX)).toArray(String[]::new);

		// The two predefined-template radios sit directly one below the other, and a single dropdown follows.
		predefinedPersoTemplate = new Button(leftComposite, SWT.RADIO);
		predefinedPersoTemplate.setText("Predefined Perso Template");
		predefinedPersoTemplate.setToolTipText("Use a predefined personalization template");
		predefinedPersoTemplate.setSelection(true);
		predefinedPersoTemplate.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			if (predefinedPersoTemplate.getSelection()) {
				showPredefinedProfiles(false);
			}
		}));

		predefinedUbPersoTemplate = new Button(leftComposite, SWT.RADIO);
		predefinedUbPersoTemplate.setText("Predefined UB Perso Template");
		predefinedUbPersoTemplate.setToolTipText("Use a predefined UB personalization template");
		predefinedUbPersoTemplate.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			if (predefinedUbPersoTemplate.getSelection()) {
				showPredefinedProfiles(true);
			}
		}));

		Label lblSelectTheProfile = new Label(leftComposite, SWT.NONE);
		lblSelectTheProfile.setText("Select the profile:");
		lblSelectTheProfile.setToolTipText("Choose a personalization profile from the list");

		// Single dropdown, initially offering the default (non-UB) profiles since that radio starts selected.
		profileCombo = new Combo(leftComposite, SWT.DROP_DOWN | SWT.READ_ONLY);
		profileCombo.setItems(nonUbProfiles);
		if (nonUbProfiles.length > 1) {
			profileCombo.select(1);
		} else if (nonUbProfiles.length > 0) {
			profileCombo.select(0);
		}
		GridData comboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		comboData.widthHint = INPUT_WIDTH;
		profileCombo.setLayoutData(comboData);
		profileCombo.setToolTipText("Available profiles: " + String.join(", ", nonUbProfiles));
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

		Label lblSelectedFile = new Label(leftComposite, SWT.NONE);
		lblSelectedFile.setText("Selected File:");
		lblSelectedFile.setToolTipText("The currently selected profile file");
		GridData fileLabelData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileLabelData.verticalIndent = 12;
		lblSelectedFile.setLayoutData(fileLabelData);

		// Left-aligned (default). A path too long for the field is scrolled to its end, so the
		// file name stays visible (see updateProfileFileScroll()).
		profileFile = new Text(leftComposite, SWT.BORDER);
		// Never editable: it is a display-only field. It stays enabled (see
		// setProfileSelectionEnabled) so the full path is always visible on hover.
		profileFile.setEditable(false);
		GridData fileTextData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		fileTextData.widthHint = INPUT_WIDTH;
		profileFile.setLayoutData(fileTextData);
		// Re-decide start/end scrolling once the real field width is known (and on later resizes).
		profileFile.addListener(SWT.Resize, e -> updateProfileFileScroll());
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
		updateProfileFileScroll();
		boolean noProfile = ProcessWizard.NO_PROFILE_SELECTED.equals(text);
		profileFile.setForeground(noProfile ? profileFile.getDisplay().getSystemColor(SWT.COLOR_RED) : null);
	}

	/**
	 * Shows the start of the "Selected File" text while it fits the field (so a short path stays
	 * left-aligned as usual), and its end once it does not (so a long path shows the file name, flush
	 * with the right edge). A {@code Text}'s alignment cannot be changed after creation, hence this is
	 * done by scrolling: the caret position decides which part of an overlong text is visible.
	 */
	private void updateProfileFileScroll() {
		if (profileFile == null || profileFile.isDisposed()) {
			return;
		}
		int available = profileFile.getClientArea().width;
		if (available <= 0) {
			available = INPUT_WIDTH; // not laid out yet
		}
		int textWidth;
		GC gc = new GC(profileFile);
		try {
			gc.setFont(profileFile.getFont());
			textWidth = gc.textExtent(profileFile.getText()).x;
		} finally {
			gc.dispose();
		}
		boolean overflows = textWidth > available - PROFILE_FILE_SCROLL_MARGIN;
		profileFile.setSelection(overflows ? profileFile.getCharCount() : 0);
		profileFile.showSelection();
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
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, true, true);
		rightData.minimumWidth = ProcessWizard.RIGHT_AREA_MIN_WIDTH; // floor width; grabs the rest
		rightData.minimumHeight = ProcessWizard.RIGHT_AREA_MIN_HEIGHT;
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
			return;
		}
		// The just-saved file is now the selected profile source: switch to "Perso from file",
		// show its path under "Selected File" and its name in the flow bar / Retrieved Data header.
		selectSavedFile(targetPath);
	}

	/**
	 * Switches the profile source to "Perso from file" pointing at the just-saved file: selects the
	 * radio, fills the "Selected File" field, and sets the file name in the flow bar and the Retrieved
	 * Data header. The Retrieved Data already shows the adapted (edited) profile, so it is not
	 * reloaded here.
	 *
	 * @param targetPath the file the profile was saved to
	 */
	private void selectSavedFile(String targetPath) {
		ProfileMetadata metadata = new ProfileMetadata(targetPath.trim().replace("\\", "/"), false);
		predefinedPersoTemplate.setSelection(false);
		predefinedUbPersoTemplate.setSelection(false);
		persoFromFile.setSelection(true);
		clearProfileCombos();
		wizard.setProfileSelection(metadata.getFileName());
		retrievedData.setProfileName(metadata.getFileName());
		setProfileFileText(targetPath);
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

	/**
	 * Fills the single dropdown with the predefined profiles of the selected kind (UB or default),
	 * selects a default entry and loads it. Invoked whenever a predefined-template radio is chosen.
	 *
	 * @param ub {@code true} for the "UB" profiles, {@code false} for the default profiles
	 */
	private void showPredefinedProfiles(boolean ub) {
		String[] items = ub ? ubProfiles : nonUbProfiles;
		profileCombo.setItems(items);
		profileCombo.setToolTipText("Available profiles: " + String.join(", ", items));
		if (items.length == 0) {
			profileCombo.deselectAll();
			wizard.setProfileSelection(null);
			clearRightArea();
			return;
		}
		// Keep the previous default: index 1 for the non-UB list (skips the default profile), else index 0.
		profileCombo.select(!ub && items.length > 1 ? 1 : 0);
		onProfileSelected(profileCombo.getText().trim());
	}

	private void onProfileSelected(String profileName) {
		// Selecting a profile from a dropdown implies one of the predefined-template sources;
		// UB profiles belong to the "Predefined UB Perso Template" radio, all others to the
		// "Predefined Perso Template" radio. Switch the radio group accordingly (SWT does not
		// deselect sibling radios on programmatic setSelection, so do it manually).
		boolean isUbProfile = profileName.startsWith(UB_PROFILE_PREFIX);
		predefinedPersoTemplate.setSelection(!isUbProfile);
		predefinedUbPersoTemplate.setSelection(isUbProfile);
		persoFromFile.setSelection(false);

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
			// If nothing can be loaded for that name, treat it as "no profile selected" so the previously
			// shown data is cleared.
			handleNoProfileSelected();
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

	/**
	 * Clears the predefined-template dropdown selection. When neither predefined radio is selected
	 * (e.g. the "Perso from file" source is active), the dropdown is emptied entirely so it offers no
	 * profiles until a predefined radio is chosen again.
	 */
	private void clearProfileCombos() {
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		if (!predefinedPersoTemplate.getSelection() && !predefinedUbPersoTemplate.getSelection()) {
			profileCombo.setItems(new String[0]);
			profileCombo.setToolTipText("");
		}
	}

	private void handleNoProfileSelected() {
		clearProfileCombos();
		wizard.setProfileSelection(null);
		retrievedData.setProfileName(null);
		setProfileFileText(ProcessWizard.NO_PROFILE_SELECTED);
		clearRightArea();
	}


	private void onProfileFileSelected() {
		// The own file chooser: unlike SWT's native FileDialog its labels and buttons are English
		// regardless of the operating system's display language.
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.OPEN);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_PROFILES);
		fileDialog.setText("Select a profile file");
		fileDialog.setFilterExtensions(new String[] { "*.perso", "*.*" });
		fileDialog.setFilterNames(new String[] { "Perso files (*.perso)", "All files (*.*)" });

		String filePath = fileDialog.openDlg();
		if (filePath != null && !filePath.trim().isEmpty()) {
			clearProfileCombos();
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
}