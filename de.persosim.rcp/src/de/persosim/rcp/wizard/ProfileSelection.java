package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.log;
import static org.globaltester.logging.BasicLogger.logException;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.Platform;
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
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.simulator.CommandParser;
import de.persosim.simulator.log.PersoSimLogTags;
import jakarta.annotation.Nullable;

import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.PersonalizationFactory;
import de.persosim.simulator.perso.ProfilePurpose;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.ProfileHistory;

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

	/*
	 * The file name determines the kind of a profile. The shipped files are named
	 * <kind>_<number>_<initial>-<FAMILY-NAME>, e.g. UB_03_M-GARCIA-LOPEZ.perso, so the prefix is the kind
	 * plus the separating underscore. The Profile* names of older PersoSim versions are still recognised, so
	 * a file kept from such a version, or made by hand, is sorted in as well.
	 */
	/** Predefined profiles whose file name starts with one of these are offered under the "UB" template. */
	private static final List<String> UB_PROFILE_PREFIXES = List.of("UB_", "ProfileUB");
	/** File-name prefixes of the residence-permit profiles (elektronischer Aufenthaltstitel). */
	private static final List<String> EAT_PROFILE_PREFIXES = List.of("eAT_", "ProfileAT");
	/** File-name prefixes of the unsupported profiles. */
	private static final List<String> SPECIAL_CHARACTERS_PROFILE_PREFIXES = List.of("SP_", "ProfileSpecial");

	/**
	 * The kinds of bundled profiles the dropdown offers, in the order of their radio buttons. A profile's
	 * kind is decided by its file name, with the same rule as for the UB profiles: the first kind whose
	 * prefix matches wins, everything else is an nPA profile.
	 */
	private enum ProfileKind {

		/** Profiles of the German ID card. This is the catch-all, so it has no prefix of its own. */
		NPA("nPA Standard Profiles  ", "Use one of the nPA standard profiles shipped with PersoSim", null),
		/** Profiles of the electronic residence permit. */
		EAT("eAT Standard Profiles  ", "Use one of the eAT standard profiles shipped with PersoSim",
				EAT_PROFILE_PREFIXES),
		/** Profiles of the eID card for union citizens. */
		UB("UB Standard Profiles  ", "Use one of the UB standard profiles shipped with PersoSim", UB_PROFILE_PREFIXES),
		/** Unsupported Profiles. */
		SPECIAL_CHARACTERS("Unsupported Profiles  ",
				"Use one of the unsupported profiles shipped with PersoSim",
				SPECIAL_CHARACTERS_PROFILE_PREFIXES);

		// The trailing spaces of the labels work around the SWT radio-button clipping bug, so do not remove them.
		private final String label;
		private final String tooltip;
		private final List<String> prefixes;

		ProfileKind(String label, String tooltip, List<String> prefixes) {
			this.label = label;
			this.tooltip = tooltip;
			this.prefixes = prefixes;
		}

		/**
		 * @param fileName a profile's file name
		 * @return the kind it belongs to; {@link #NPA} for everything that matches no prefix
		 */
		static ProfileKind of(String fileName) {
			for (ProfileKind kind : values()) {
				if (kind.prefixes == null) {
					continue;
				}
				for (String prefix : kind.prefixes) {
					if (fileName.startsWith(prefix)) {
						return kind;
					}
				}
			}
			return NPA;
		}
	}
	private static final int INPUT_WIDTH = 240;

	/** Slack (caret/border) before the "Selected File" text counts as too long for its field. */
	private static final int PROFILE_FILE_SCROLL_MARGIN = 4;

	private Combo profileCombo;
	private Text profileFile;

	/** The offered profiles per kind, filled once from {@link #profileMetadataList}. */
	private final Map<ProfileKind, String[]> profilesByKind = new EnumMap<>(ProfileKind.class);
	/** The radio button of each kind, in the order of the enum. */
	private final Map<ProfileKind, Button> kindRadios = new EnumMap<>(ProfileKind.class);
	/** Offers the profiles selected last, across all sources. See {@link ProfileHistory}. */
	private Button profileHistory;
	private Button persoFromFile;

	private final ProcessWizard wizard;

	private List<ProfileMetadata> profileMetadataList = new ArrayList<>();

	/**
	 * The profiles currently offered under "Profile History", in the order of the dropdown. The
	 * selection is resolved by index, because two profiles from history may share a file name.
	 */
	private List<ProfileMetadata> profileHistoryMetadataList = new ArrayList<>();

	/** Folder of the profiles shipped with the simulator bundle, used to spot bundled profiles from history. */
	private String profilesRootPath = "";

	/** The personalization of the currently selected profile, or {@code null} if none is selected. */
	private DefaultPersonalization selectedPerso;

	/** {@code true} while the Retrieved Data is being edited (Start Simulation stays disabled then). */
	private boolean editingActive;

	/**
	 * {@code true} while a profile loaded by a command is shown. Nobody may be at the screen then (the
	 * PersoSimController drives the application from a script), so no dialog is opened and every finding goes
	 * to the log.
	 */
	private boolean showingCommandLoad;

	/** Set by the remote control while one of its calls runs (see {@code PersoSimRemoteControlImpl}). */
	private static final String PREF_NON_INTERACTIVE = "PREF_NON_INTERACTIVE";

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

		// A personalization loaded by a command - "loadperso" from the PersoSimController (remote control), the
		// console or the log window's "Load Profile" - is shown here exactly as if the user had selected it. The
		// command runs on its own thread (for the remote control an HTTP thread), hence the hand-over.
		Display display = getDisplay();
		Consumer<Path> loadedListener = path -> {
			// Asked here, on the command's thread: the remote control is non-interactive only while its call
			// runs, and the hand-over below comes later.
			boolean remoteCall = Boolean.parseBoolean(PersoSimPreferenceManager.getPreference(PREF_NON_INTERACTIVE));
			if (!display.isDisposed()) {
				display.asyncExec(() -> {
					if (!isDisposed()) {
						showLoadedProfile(path, remoteCall);
					}
				});
			}
		};
		CommandParser.addPersonalizationLoadedListener(loadedListener);
		addDisposeListener(e -> CommandParser.removePersonalizationLoadedListener(loadedListener));
	}

	/**
	 * Shows a personalization that a command loaded into the simulator as the selected profile, in the same
	 * state a user selection would leave: a shipped profile under its kind with the dropdown on it, anything
	 * else under "Profile from file" with its path. The Retrieved Data, the flow bar and the profile history
	 * are updated as for a user selection.
	 * <p>
	 * Unlike a user, a command cannot be held back while the Retrieved Data is being edited, because the card
	 * has already changed. Unsaved changes are therefore discarded (with a log entry) so the screen matches
	 * the card.
	 *
	 * @param path       the file the command loaded
	 * @param remoteCall whether the command came through the remote control (the PersoSimController)
	 */
	void showLoadedProfile(Path path, boolean remoteCall) {
		showingCommandLoad = true;
		try {
			showLoadedProfileQuietly(path, remoteCall);
		} finally {
			showingCommandLoad = false;
		}
	}

	private void showLoadedProfileQuietly(Path path, boolean remoteCall) {
		// An open profile dropdown would go on offering the previous choice, and the user's next click in it
		// would undo what the command loaded: it is closed before the selection changes underneath it.
		if (profileCombo != null && !profileCombo.isDisposed()) {
			profileCombo.setListVisible(false);
		}
		Path loaded = path.toAbsolutePath().normalize();
		if (editingActive) {
			log(ProfileSelection.class, "Unsaved changes of the shown profile are discarded: '" + loaded
					+ "' was loaded by a command", LogLevel.WARN);
		}
		log(ProfileSelection.class, "Showing the profile loaded by a command: '" + loaded + "'", LogLevel.INFO);
		ProfileMetadata shipped = profileMetadataList.stream()
				.filter(candidate -> loaded.equals(Path.of(candidate.getAbsolutePath()).toAbsolutePath().normalize()))
				.filter(candidate -> isOffered(candidate.getFileName())).findFirst().orElse(null);
		if (shipped != null) {
			selectShippedProfile(shipped.getFileName());
		} else {
			selectKindRadio(null);
			profileHistory.setSelection(false);
			persoFromFile.setSelection(true);
			// Below the profiles root the simulator loaded it with its overlay, so it is shown with it too.
			String absolute = loaded.toString().replace("\\", "/");
			loadProfileFile(absolute, !profilesRootPath.isEmpty() && absolute.startsWith(profilesRootPath + "/"));
		}
		wizard.profileLoadedByCommand(loaded.getFileName().toString(), remoteCall);
	}

	/**
	 * Says that a profile could not be loaded: in a dialog when the user picked it, in the log when a command
	 * loaded it (see {@link #showingCommandLoad}).
	 *
	 * @param path the profile file
	 */
	private void reportInvalidProfile(String path) {
		if (showingCommandLoad) {
			log(ProfileSelection.class, "The profile '" + path + "' loaded by a command could not be shown",
					LogLevel.ERROR);
			return;
		}
		ThemedMessageDialog.openWarning(getShell(), "Invalid profile",
				"Invalid profile '" + path + "' could not be loaded.\n\nPlease load a valid profile!");
	}

	/**
	 * Selects a shipped profile the way picking it from the dropdown does: its kind's radio, the dropdown
	 * filled with that kind and set to the profile, then the profile applied.
	 *
	 * @param fileName the profile's file name
	 */
	private void selectShippedProfile(String fileName) {
		ProfileKind kind = ProfileKind.of(fileName);
		String[] items = profilesByKind.getOrDefault(kind, new String[0]);
		profileCombo.setItems(items);
		profileCombo.select(Arrays.asList(items).indexOf(fileName));
		onProfileSelected(fileName);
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
				profilesRootPath = folder.getAbsolutePath().trim().replace("\\", "/");
				profileMetadataList = populateProfileList(folder);
			}
		} catch (IOException e) {
			BasicLogger.logException(ProfileSelection.class, e, LogLevel.ERROR);
		}
	}

	/**
	 * @param fileName the profile's file name
	 * @return whether the profile is shown at all, see {@link ProfileHelper#profilesNotShown()}. It stays in
	 *         {@link #profileMetadataList}, so a stored profile history entry pointing at it still resolves.
	 */
	private static boolean isOffered(String fileName) {
		return ProfileHelper.isProfileShown(fileName);
	}

	private List<ProfileMetadata> populateProfileList(File folder) {
		if (!folder.isDirectory()) {
			throw new IllegalArgumentException("provided File object must be a folder");
		}
		List<ProfileMetadata> profileList = new ArrayList<>();
		Path startPath = Paths.get(folder.getAbsolutePath());
		try (Stream<Path> stream = Files.walk(startPath)) {
			profileList = stream.filter(Files::isRegularFile) // files only
					.sorted(PROFILE_ORDER)
					.map(path -> new ProfileMetadata(path.toAbsolutePath().toString().trim().replace("\\", "/"), true))
					.toList();
		} catch (IOException e) {
			BasicLogger.logException(ProfileSelection.class, e, LogLevel.ERROR);
		}
		return profileList;
	}

	/**
	 * The order the profiles are offered in: by path ignoring case, then by exact name where two differ only
	 * in case. Files.walk returns files in file-system order: alphabetical on NTFS, hash order on ext4 and
	 * unspecified on APFS. Ignoring case matches the order Windows shows.
	 */
	static final Comparator<Path> PROFILE_ORDER = Comparator
			.comparing((Path path) -> path.toString().replace('\\', '/'), String.CASE_INSENSITIVE_ORDER)
			.thenComparing(path -> path.toString().replace('\\', '/'));

	private void createLeftArea(Composite parent) {
		// A panel class of its own, so the stylesheet reaches it by element name (see WizardLeftPanel).
		leftComposite = new WizardLeftPanel(parent, SWT.BORDER);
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

		// The bundled profiles per kind. The active radio decides which set the single dropdown offers.
		for (ProfileKind kind : ProfileKind.values()) {
			// An offered hidden profile comes last, so the first entry, which is selected by default, stays
			// nPA_01.
			profilesByKind.put(kind, profileMetadataList.stream().map(ProfileMetadata::getFileName)
					.filter(ProfileSelection::isOffered).filter(name -> ProfileKind.of(name) == kind)
					.sorted(Comparator.comparing(ProfileHelper.PROFILES_NOT_SHOWN::contains))
					.toArray(String[]::new));
		}

		// The list-based sources sit directly below each other, the profile kinds first and the profiles from
		// history last. The single dropdown below them offers the set of the active radio.
		for (ProfileKind kind : ProfileKind.values()) {
			Button radio = new Button(leftComposite, SWT.RADIO);
			radio.setText(kind.label);
			radio.setToolTipText(kind.tooltip);
			radio.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
				if (radio.getSelection()) {
					showPredefinedProfiles(kind);
				}
			}));
			kindRadios.put(kind, radio);
		}
		kindRadios.get(ProfileKind.NPA).setSelection(true);

		profileHistory = new Button(leftComposite, SWT.RADIO);
		profileHistory.setText("Profile History  "); // SWT-RADIO-Button-Clipping-Bug: do not remove trailing
														// spaces!
		profileHistory.setToolTipText(
				"Offer the " + ProfileHistory.MAX_ENTRIES + " profiles selected last, most recent first");
		profileHistory.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			if (profileHistory.getSelection()) {
				showProfileHistory();
			}
		}));

		Label lblSelectTheProfile = new Label(leftComposite, SWT.NONE);
		lblSelectTheProfile.setText("Select the profile:");
		lblSelectTheProfile.setToolTipText("Choose a personalization profile from the list");

		// Single dropdown, initially offering the nPA profiles since that radio starts selected.
		String[] initialItems = profilesByKind.get(ProfileKind.NPA);
		profileCombo = new Combo(leftComposite, SWT.DROP_DOWN | SWT.READ_ONLY);
		profileCombo.setItems(initialItems);
		if (initialItems.length > 0) {
			profileCombo.select(0);
		}
		GridData comboData = new GridData(SWT.BEGINNING, SWT.CENTER, false, false);
		comboData.widthHint = INPUT_WIDTH;
		profileCombo.setLayoutData(comboData);
		profileCombo.setToolTipText(profileComboTooltip(null, initialItems));
		profileCombo.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
			if (profileHistory.getSelection()) {
				// The profiles from history are resolved by index, since two of them may share a file name.
				onHistoryEntrySelected(profileCombo.getSelectionIndex());
				return;
			}
			String selected = profileCombo.getText().trim();
			if (!selected.isEmpty()) {
				onProfileSelected(selected);
			}
		}));

		persoFromFile = new Button(leftComposite, SWT.RADIO);
		persoFromFile.setText("Profile from file  "); // SWT-RADIO-Button-Clipping-Bug: do not remove trailing
															  // spaces!
		persoFromFile.setToolTipText("Load a profile from disk (open file dialog)");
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
		// A display-only field: it uses the read-only surface and the text colour of the scheme. The system
		// colours do not follow the stylesheet and gave a light field with light text.
		ValidatedInput.applyFieldColours(profileFile, false);
		// Re-decide start/end scrolling once the real field width is known (and on later resizes).
		profileFile.addListener(SWT.Resize, e -> updateProfileFileScroll());
		setProfileFileText(ProcessWizard.NO_PROFILE_SELECTED);

		// Draws the (blinking) red highlight border around the "Selected File" field.
		profileFile.getParent().addPaintListener(e -> {
			if (blinkBorderVisible && !profileFile.isDisposed()) {
				var bounds = profileFile.getBounds();
				e.gc.setForeground(ThemeColors.color(profileFile.getDisplay(), ThemeColors.Key.MESSAGE_ERROR));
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
		profileFile.setForeground(ThemeColors.color(profileFile.getDisplay(),
				noProfile ? ThemeColors.Key.MESSAGE_ERROR : ThemeColors.Key.INPUT_TEXT));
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
	 * Reports to the wizard whether a profile is selected and whether it has unsaved changes. In either case
	 * the wizard greys out "Start Simulation" and gives the reason in its tooltip.
	 */
	private void updateStartSimulationEnabled() {
		wizard.setProfileState(selectedPerso != null, editingActive);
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
			ThemedMessageDialog.openWarning(getShell(), "Nothing to save", "No profile is currently selected.");
			return;
		}
		try {
			PersonalizationFactory.marshal(selectedPerso, targetPath);
		} catch (Exception ex) {
			logException(ex.getMessage(), ex, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
			ThemedMessageDialog.openError(getShell(), "Save failed",
					"Could not save the profile to '" + targetPath + "':\n" + ex.getMessage());
			return;
		}
		// The just-saved file is now the selected profile source: switch to "Profile from file",
		// show its path under "Selected File" and its name in the flow bar / Retrieved Data header.
		selectSavedFile(targetPath);
	}

	/**
	 * Switches the profile source to "Profile from file" pointing at the just-saved file: selects the
	 * radio, fills the "Selected File" field, and sets the file name in the flow bar and the Retrieved
	 * Data header. The Retrieved Data already shows the adapted (edited) profile, so it is not
	 * reloaded here.
	 *
	 * @param targetPath the file the profile was saved to
	 */
	private void selectSavedFile(String targetPath) {
		ProfileMetadata metadata = new ProfileMetadata(targetPath.trim().replace("\\", "/"), false);
		selectKindRadio(null);
		profileHistory.setSelection(false);
		persoFromFile.setSelection(true);
		clearProfileCombos();
		wizard.setProfileSelection(metadata.getFileName(), retrievedData.shownProfileName());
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
	 * Puts the purpose of the given profile into the dropdown's tooltip.
	 *
	 * @param fileName the selected profile's file name, or {@code null} for none
	 */
	private void updateProfileComboTooltip(@Nullable String fileName) {
		if (profileCombo != null && !profileCombo.isDisposed()) {
			profileCombo.setToolTipText(profileComboTooltip(fileName, profileCombo.getItems()));
		}
	}

	/**
	 * Builds the profile dropdown's tooltip: the selected profile's name and, below it, the purpose
	 * of that profile, the same sentence the generated profile overview
	 * ({@code persosim-profiles.html}) prints under its name. With nothing selected, or for a profile this
	 * build does not know (one a user made themselves), the tooltip lists the profiles the dropdown offers.
	 *
	 * @param fileName the selected profile's file name, or {@code null} for none
	 * @param offered  the file names the dropdown currently holds
	 * @return the tooltip text, never {@code null}
	 */
	static String profileComboTooltip(@Nullable String fileName, String[] offered) {
		String purpose = ProfilePurpose.of(fileName);
		if (purpose != null && !purpose.isBlank()) {
			return fileName + "\n\n" + purpose;
		}
		return "Available profiles: " + String.join(", ", offered == null ? new String[0] : offered);
	}

	/**
	 * Fills the dropdown with the profiles of the given kind and selects its first entry. A kind without
	 * profiles leaves the dropdown empty and the selection cleared.
	 *
	 * @param kind the profile kind whose radio was picked
	 */
	private void showPredefinedProfiles(ProfileKind kind) {
		String[] items = profilesByKind.getOrDefault(kind, new String[0]);
		profileCombo.setItems(items);
		updateProfileComboTooltip(null);
		if (items.length == 0) {
			// A kind without profiles means "no profile selected": reset the shown data, the header and the
			// file line so nothing of the previously selected profile remains.
			profileCombo.deselectAll();
			handleNoProfileSelected();
			return;
		}
		profileCombo.select(0);
		onProfileSelected(profileCombo.getText().trim());
	}

	/**
	 * Selects the radio of the given kind and deselects every other profile source (SWT does not
	 * deselect sibling radios on a programmatic {@code setSelection}).
	 *
	 * @param kind the kind to select, or {@code null} for none of the kinds
	 */
	private void selectKindRadio(ProfileKind kind) {
		for (Map.Entry<ProfileKind, Button> entry : kindRadios.entrySet()) {
			entry.getValue().setSelection(entry.getKey() == kind);
		}
	}

	/** @return whether one of the profile-kind radios is selected */
	private boolean isKindSelected() {
		return kindRadios.values().stream().anyMatch(Button::getSelection);
	}

	private void onProfileSelected(String profileName) {
		// Selecting a profile from a dropdown implies one of the profile-kind sources, and the file name decides
		// which one (see ProfileKind.of).
		selectKindRadio(ProfileKind.of(profileName));
		profileHistory.setSelection(false);
		persoFromFile.setSelection(false);

		ProfileMetadata metadata = profileMetadataList.stream().filter(n -> profileName.equals(n.getFileName()))
				.findFirst().orElse(null);
		applySelectedProfile(metadata, profileName);
	}

	/**
	 * Applies the profile picked under "Profile History".
	 *
	 * @param index the index within the dropdown, i.e. within {@link #profileHistoryMetadataList}
	 */
	private void onHistoryEntrySelected(int index) {
		if (index < 0 || index >= profileHistoryMetadataList.size()) {
			return;
		}
		selectKindRadio(null);
		profileHistory.setSelection(true);
		persoFromFile.setSelection(false);

		ProfileMetadata metadata = profileHistoryMetadataList.get(index);
		applySelectedProfile(metadata, metadata.getFileName());
	}

	/**
	 * Loads and shows the given profile and records it as the most recently selected one, so it is
	 * offered under "Profile History" next time.
	 *
	 * @param metadata    the profile to apply, or {@code null} if the name could not be resolved
	 * @param profileName the name shown in the wizard and the Retrieved Data header
	 */
	private void applySelectedProfile(ProfileMetadata metadata, String profileName) {
		wizard.setProfileSelection(profileName);
		retrievedData.setProfileName(profileName);
		// The dropdown says what the picked profile is there for, as the generated overview does.
		updateProfileComboTooltip(profileName);
		if (profileFile != null) {
			setProfileFileText(metadata == null ? "" : metadata.getAbsolutePath()); // full path in tooltip
		}

		if (metadata == null) {
			// If nothing can be loaded for that name, treat it as "no profile selected" so the previously
			// shown data is cleared.
			handleNoProfileSelected();
			return;
		}

		DefaultPersonalization perso = metadata.getPerso();
		if (perso == null) {
			reportInvalidProfile(metadata.getAbsolutePath());
			handleNoProfileSelected();
			return;
		}
		rememberSelectedProfile(metadata.getAbsolutePath());
		updateRightArea(perso);
		// Now that the file is loaded, the flow bar can name the class it holds as well.
		wizard.setProfileSelection(profileName, RetrievedDataPanel.profileNameOf(perso));
	}

	/**
	 * Records a successfully loaded profile in the {@link ProfileHistory} and keeps the profiles from history
	 * dropdown in sync while it is the active source.
	 *
	 * @param absolutePath the profile's absolute path
	 */
	private void rememberSelectedProfile(String absolutePath) {
		if (!isOffered(new File(absolutePath).getName())) {
			return; // it is never offered, so it must not enter the profiles from history through a file selection
		}
		ProfileHistory.remember(absolutePath);
		if (profileHistory.getSelection()) {
			// Rebuild the list so the just-selected profile is at the top, keeping it selected.
			showProfileHistory(absolutePath);
		}
	}

	/** Offers the profiles selected last and applies the first one. */
	private void showProfileHistory() {
		showProfileHistory(null);
	}

	/**
	 * Fills the dropdown with the profiles selected last, most recent first.
	 *
	 * @param pathToSelect the profile to keep selected, or {@code null} to apply the most recent one
	 */
	private void showProfileHistory(String pathToSelect) {
		profileHistoryMetadataList = new ArrayList<>();
		for (String path : ProfileHistory.get()) {
			if (!isOffered(new File(path).getName())) {
				continue; // a profile that is not shown anywhere must not appear among the profiles from history either
			}
			// Prefer the metadata of the bundled profiles (they are created with their overlay profile
			// applied). Everything else is a file the user picked and is loaded as such.
			profileHistoryMetadataList.add(profileMetadataList.stream()
					.filter(candidate -> path.equals(candidate.getAbsolutePath())).findFirst()
					.orElseGet(() -> new ProfileMetadata(path, path.startsWith(profilesRootPath))));
		}

		String[] items = profileHistoryMetadataList.stream().map(ProfileMetadata::getFileName).toArray(String[]::new);
		profileCombo.setItems(items);
		profileCombo.setToolTipText(profileHistoryMetadataList.isEmpty() ? "No profile selected yet"
				: "Profiles selected last: " + profileHistoryMetadataList.stream().map(ProfileMetadata::getAbsolutePath)
						.reduce((a, b) -> a + ", " + b).orElse(""));
		if (items.length == 0) {
			// Without a profile in history, like a kind without profiles, this means "no profile selected", so the
			// shown data must be cleared.
			profileCombo.deselectAll();
			handleNoProfileSelected();
			return;
		}

		int index = 0;
		if (pathToSelect != null) {
			for (int i = 0; i < profileHistoryMetadataList.size(); i++) {
				if (pathToSelect.equals(profileHistoryMetadataList.get(i).getAbsolutePath())) {
					index = i;
					break;
				}
			}
		}
		profileCombo.select(index);
		if (pathToSelect == null) {
			// Freshly switched to the profiles from history: apply the most recent profile.
			onHistoryEntrySelected(index);
		}
	}

	/**
	 * Clears the predefined-template dropdown selection. When no list-based source is selected (e.g. the
	 * "Profile from file" source is active), the dropdown is emptied entirely so it offers no profiles
	 * until a profile kind or the profiles from history are chosen again.
	 */
	private void clearProfileCombos() {
		profileCombo.clearSelection();
		profileCombo.deselectAll();
		if (!isKindSelected() && !profileHistory.getSelection()) {
			profileCombo.setItems();
			profileCombo.setToolTipText("");
		}
	}

	private void handleNoProfileSelected() {
		clearProfileCombos();
		updateProfileComboTooltip(null);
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
		fileDialog.setFilterExtensions(PersoSimFileDialog.PROFILE_FILTER_EXTENSIONS);
		fileDialog.setFilterNames(PersoSimFileDialog.PROFILE_FILTER_NAMES);
		// A profile that is never offered must not be pickable here either.
		fileDialog.setHiddenFileNames(ProfileHelper.profilesNotShown());

		String filePath = fileDialog.openDlg();
		if (filePath != null && !filePath.trim().isEmpty()) {
			loadProfileFile(filePath, false);
		} else {
			// File dialog cancelled with no file chosen: no profile is selected.
			handleNoProfileSelected();
		}
	}

	/**
	 * Loads and shows a profile file under "Profile from file" - what choosing it in the file dialog does,
	 * and what a profile loaded by a command that is none of the shipped ones does.
	 *
	 * @param filePath           the profile file
	 * @param withOverlayProfile whether the profile's overlay (its persisted RI keys) is applied
	 */
	private void loadProfileFile(String filePath, boolean withOverlayProfile) {
		clearProfileCombos();
		ProfileMetadata metadata = new ProfileMetadata(filePath.trim().replace("\\", "/"), withOverlayProfile);
		wizard.setProfileSelection(metadata.getFileName());
		retrievedData.setProfileName(metadata.getFileName());
		setProfileFileText(filePath); // tooltip = full path
		// Keep the Retrieved Data in sync with the chosen file.
		DefaultPersonalization perso = metadata.getPerso();
		if (perso == null) {
			reportInvalidProfile(metadata.getAbsolutePath());
			handleNoProfileSelected();
			return;
		}
		wizard.setProfileSelection(metadata.getFileName(), RetrievedDataPanel.profileNameOf(perso));
		// A profile loaded from a file counts for the profiles from history just like a predefined one.
		rememberSelectedProfile(metadata.getAbsolutePath());
		updateRightArea(perso);
	}
}