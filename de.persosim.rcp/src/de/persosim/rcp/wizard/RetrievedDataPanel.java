package de.persosim.rcp.wizard;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

import jakarta.annotation.Nullable;

import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.ProfilePurpose;
import de.persosim.simulator.perso.export.Profile;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.perso.export.ProfileMapper;
import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;

/**
 * Container used on the Profile Selection and Simulation pages. It owns a single fixed header bar
 * (the "Retrieved Data" title plus the Edit/Done button and, on Profile Selection, an "Export to
 * JSON" button that is active only outside edit mode) that never scrolls, and below it a shared
 * {@link ScrolledComposite} holding the stacked sections: the {@link EIDPanel} ("eID") and the
 * {@link CredentialPanel} ("Credentials"), top to bottom. The {@link RIKeyPairPanel} ("RI Key Pairs"),
 * {@link SignatureSettingsPanel} (re-sign the security EFs) and {@link TrustPointsPanel} (CVCA trust
 * anchor) exist only where the edit button is shown (Profile Selection), not on the view-only
 * Simulation page, and are shown only with the "Expert Mode" checkbox checked.
 * <p>
 * Editing needs no explicit "Edit": the fields are editable right away, and the first change puts the panel
 * into edit mode, which shows the "Done" button and blocks the simulation. Done drives saving across all
 * contained {@link ProfileSectionPanel} sections (and any future ones): entering edit mode makes every
 * section editable; "Done" validates, offers to save the changes of all sections into one profile file,
 * and leaves edit mode. One shared vertical scrollbar covers all elements of all sections.
 */
public class RetrievedDataPanel extends Composite {

	private static final String RIGHT_PANEL = "rightPanel";

	/** Marker appended to the header title when any section has an unsaved change. */
	private static final String CHANGED_MARKER = " *";

	private final ScrolledComposite scroll;
	private final Composite content;
	private final EIDPanel eidPanel;
	private final CredentialPanel credentialPanel;
	private final RIKeyPairPanel riKeyPairPanel;
	private final SignatureSettingsPanel signatureSettingsPanel;
	private final TrustPointsPanel trustPointsPanel;
	/** All editable sections the Edit/Done button acts on (top to bottom). */
	private final List<ProfileSectionPanel> sections;

	/**
	 * Whether this instance may be edited at all. The Simulation page shows the very same panel purely for
	 * reading, so there every section is read-only and no change can start edit mode.
	 */
	private final boolean editable;

	/** Title text when it is not shortened. The tooltip then explains the panel. */
	private static final String HEADER_TOOLTIP = "Displayed data read from the selected personalization profile";

	private Label header;
	/** The title in full. What the label shows may be shortened to the width it got. */
	private String headerFullText;
	private Button editButton;
	private Button expertModeCheckbox;
	private Button exportButton;
	private boolean editing;
	/** Profile file name shown in the header and pre-filled in the save dialog. */
	private String profileName = "";
	/** The personalization currently displayed (shared by all sections), or {@code null}. */
	private Personalization currentPerso;
	/** Whether the sections were last made editable; {@code null} before the first decision. */
	private Boolean sectionsEditable;
	/** Notified with the new edit state whenever edit mode is toggled. */
	private Consumer<Boolean> editListener;
	/** Invoked with the chosen target path when the user confirms saving on "Done". */
	private Consumer<String> saveHandler;

	/**
	 * @param parent         the parent composite
	 * @param showEditButton whether the header shows an "Edit" button (making the sections
	 *                       editable). When {@code false} the panel is view-only.
	 */
	public RetrievedDataPanel(Composite parent, boolean showEditButton) {
		super(parent, SWT.BORDER);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		GridLayout panelLayout = new GridLayout(1, false);
		panelLayout.marginWidth = 0;
		panelLayout.marginHeight = 0;
		panelLayout.verticalSpacing = 0;
		setLayout(panelLayout);

		// Fixed title bar (with the Edit/Done button). It stays above the scroll area and never scrolls.
		createHeaderBar(showEditButton);

		scroll = new ScrolledComposite(this, SWT.H_SCROLL | SWT.V_SCROLL);
		scroll.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		scroll.setExpandHorizontal(true);
		scroll.setExpandVertical(true);

		// Shared scroll content: the sections stacked vertically, all governed by the single scrollbar.
		content = new Composite(scroll, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridLayout contentLayout = new GridLayout(1, false);
		contentLayout.marginWidth = 0;
		contentLayout.marginHeight = 0;
		contentLayout.verticalSpacing = 6;
		content.setLayout(contentLayout);

		eidPanel = new EIDPanel(content);
		eidPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		// When a section's height changes, recompute the shared scrollbar. When its dirty state
		// changes, refresh the header's change marker.
		eidPanel.setLayoutListener(this::refreshScrollMinSize);
		eidPanel.setChangeListener(this::handleSectionChanged);

		credentialPanel = new CredentialPanel(content, SWT.NONE);
		credentialPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		credentialPanel.setChangeListener(() -> {
			handleSectionChanged();
			refreshScrollMinSize();
		});

		// The following sections exist only where editing is offered (Profile Selection), not on the
		// view-only Simulation page, and are shown only with the "Expert Mode" checkbox checked.
		if (showEditButton) {
			// RI key pairs below the credentials, part of the same Edit/Done flow.
			riKeyPairPanel = new RIKeyPairPanel(content, SWT.NONE);
			GridData riLayout = new GridData(SWT.FILL, SWT.TOP, true, false);
			riLayout.exclude = true; // hidden until expert mode
			riKeyPairPanel.setLayoutData(riLayout);
			riKeyPairPanel.setVisible(false);
			riKeyPairPanel.setChangeListener(() -> {
				handleSectionChanged();
				refreshScrollMinSize();
			});
			riKeyPairPanel.setActionsVisible(true);

			// Signature settings (re-sign the security EFs) below the RI key pairs. This is a pure edit action,
			// so it is shown only while in edit mode (and expert mode).
			signatureSettingsPanel = new SignatureSettingsPanel(content, SWT.NONE);
			GridData sigLayout = new GridData(SWT.FILL, SWT.TOP, true, false);
			sigLayout.exclude = true; // hidden until edit + expert mode
			signatureSettingsPanel.setLayoutData(sigLayout);
			signatureSettingsPanel.setVisible(false);
			signatureSettingsPanel.setChangeListener(() -> {
				handleSectionChanged();
				refreshScrollMinSize();
			});

			// Trust anchor (CVCA) import/selection, likewise an expert edit action.
			trustPointsPanel = new TrustPointsPanel(content, SWT.NONE);
			GridData trustLayout = new GridData(SWT.FILL, SWT.TOP, true, false);
			trustLayout.exclude = true; // hidden until edit + expert mode
			trustPointsPanel.setLayoutData(trustLayout);
			trustPointsPanel.setVisible(false);
			trustPointsPanel.setChangeListener(() -> {
				handleSectionChanged();
				refreshScrollMinSize();
			});

			sections = List.of(eidPanel, credentialPanel, riKeyPairPanel, signatureSettingsPanel, trustPointsPanel);
		} else {
			riKeyPairPanel = null;
			signatureSettingsPanel = null;
			trustPointsPanel = null;
			sections = List.of(eidPanel, credentialPanel);
		}

		scroll.setContent(content);
		scroll.addListener(SWT.Resize, e -> refreshScrollMinSize());
		editable = showEditButton;
		// No profile is shown yet, so both instances start read-only. The editable one becomes editable with
		// the first profile (see update). The view-only instance of the Simulation page is set read-only
		// explicitly. Otherwise the value fields keep the surface of an editable field, the DG1/DG10 drop-downs
		// can be opened and a picked entry changes the value, and DG17 is shown as its editable panel and not
		// as text.
		applySectionEditability();
		refreshScrollMinSize();
		updateHeaderText();
		updateEditButtonEnabled();
		applyExpertModeVisibility(); // start with expert features hidden (checkbox unchecked)
	}

	/** Fixed title row with the "Retrieved Data" label and (optionally) the "Done" button. */
	private void createHeaderBar(boolean showEditButton) {
		Composite headerBar = new Composite(this, SWT.NONE);
		headerBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		headerBar.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridLayout headerLayout = new GridLayout(showEditButton ? 4 : 1, false);
		headerLayout.marginWidth = 6;
		headerLayout.marginHeight = 6;
		headerBar.setLayout(headerLayout);

		header = new Label(headerBar, SWT.NONE);
		header.setText("Retrieved Data");
		header.setToolTipText(HEADER_TOOLTIP);
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");
		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		// A label's minimum width is the width of its text, so without a hint the title would push the
		// buttons out of the row and run underneath them, e.g. with a profile file name like
		// nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso. With a minimum of one pixel the buttons keep
		// their size and the title gets the remaining width, and fitHeaderToWidth then shortens the text to it.
		headerData.widthHint = 1;
		header.setLayoutData(headerData);
		// The available width is only known once the row has been laid out, and it changes with the window.
		headerBar.addListener(SWT.Resize, e -> fitHeaderToWidth());

		if (showEditButton) {
			// Order in the row: title, "Export to JSON", "Edit", "Expert Mode". The export button sits left
			// of Edit, not at the right end, so showing it in expert mode does not shift the two controls
			// the user works with all the time.
			// Export the displayed profile to a JSON file (only in expert mode, only outside edit mode).
			exportButton = new Button(headerBar, SWT.PUSH);
			exportButton.setText("Export to JSON");
			exportButton.setToolTipText("Export the displayed profile to a JSON file");
			exportButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
			exportButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> handleExportButton()));

			// There is no Edit button: the fields are editable right away and edit mode starts with the first
			// change (see handleSectionChanged). This button only finishes it, so it appears with edit mode.
			editButton = new Button(headerBar, SWT.PUSH);
			editButton.setText("Done");
			editButton.setToolTipText("Finish editing and save the changes");
			GridData doneData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
			doneData.exclude = true;
			editButton.setLayoutData(doneData);
			editButton.setVisible(false);
			editButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> handleDoneButton()));

			// Expert Mode gates the expert-only features (signature settings + JSON export). It can only
			// be toggled outside edit mode (greyed out while editing).
			expertModeCheckbox = new Button(headerBar, SWT.CHECK);
			expertModeCheckbox.setText("Expert Mode");
			expertModeCheckbox.setToolTipText("Show expert features (signature settings and JSON export)");
			expertModeCheckbox.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
			expertModeCheckbox.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
			expertModeCheckbox.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> applyExpertModeVisibility()));
		}
	}

	/**
	 * Re-lays the shared scroll content out and recomputes the scrollable size so the single
	 * scrollbar appears whenever the combined content does not fit the visible area.
	 */
	private void refreshScrollMinSize() {
		if (scroll == null || scroll.isDisposed()) {
			return;
		}
		content.layout(true, true);
		scroll.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
	}

	/**
	 * Fills all sections with the data of the given personalization. A {@code null} personalization
	 * clears them.
	 *
	 * @param perso the personalization to display, or {@code null}
	 */
	public void update(Personalization perso) {
		currentPerso = perso;
		for (ProfileSectionPanel section : sections) {
			section.update(perso);
		}
		// Without a profile nothing may be entered or changed, e.g. after "Profile from file" was cancelled.
		applySectionEditability();
		// A freshly loaded profile has no changes yet, so edit mode ends (the fields stay editable).
		setEditing(false);
		updateEditButtonEnabled();
		updateHeaderText();
		refreshScrollMinSize();
	}

	/** Clears all sections. */
	public void clear() {
		update(null);
	}

	/**
	 * Sets the profile file name shown in the header and pre-filled in the save dialog.
	 *
	 * @param name the profile file name, or {@code null}
	 */
	public void setProfileName(String name) {
		this.profileName = name == null ? "" : name;
		if (riKeyPairPanel != null && !riKeyPairPanel.isDisposed()) {
			riKeyPairPanel.setProfileName(this.profileName);
		}
		updateHeaderText();
	}

	/**
	 * Registers a callback invoked with the new edit state whenever edit mode is toggled (e.g. to
	 * disable profile selection while editing).
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setEditListener(Consumer<Boolean> listener) {
		this.editListener = listener;
	}

	/**
	 * Registers a callback invoked with the chosen target path when the user confirms saving the
	 * changed data on "Done".
	 *
	 * @param handler the callback, or {@code null} to clear it
	 */
	public void setSaveHandler(Consumer<String> handler) {
		this.saveHandler = handler;
	}

	/** @return {@code true} if any section has an unsaved change. */
	public boolean isDirty() {
		for (ProfileSectionPanel section : sections) {
			if (section.isDirty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Finishes editing across all sections. Pressing "Done" validates every section (a yellow warning is
	 * saved as entered, a red error is saved with the previous value). With unsaved changes it asks whether
	 * to save and, on a chosen file, applies the changes of all sections into the shared personalization
	 * and invokes the save handler. Cancelling the save question discards the edits and finishes edit mode,
	 * while cancelling the file dialog keeps edit mode active so the user can retry.
	 */
	private void handleDoneButton() {
		boolean hasInvalid = !validateSections();
		if (hasInvalid) {
			MessageDialog dialog = new ThemedMessageDialog(getShell(), "Invalid data",
					"""
						Some fields contain invalid values.

						Fields marked yellow (warnings) will be saved as entered.
						Fields marked red (errors) will be saved with their previous value.

						Do you want to continue?""",
					MessageDialog.WARNING, new String[] { "Save", "Cancel" }, 1);
			if (dialog.open() != 0) {
				// "Cancel" (or dialog closed): discard the unsaved edits and finish edit mode.
				revertSections();
				setEditing(false);
				return;
			}
			// "Save": restore the previous value for every field in error, so it is saved unchanged.
			revertInvalidSectionFields();
		}
		if (!hasInvalid && !isDirty()) {
			setEditing(false);
			return;
		}
		boolean confirmed = hasInvalid || ThemedMessageDialog.openConfirm(getShell(), "Save changes",
				"The retrieved data has been changed.\n\nDo you want to save it to a file?");
		if (!confirmed) {
			revertSections();
			setEditing(false);
			return;
		}
		String targetPath = openSaveFileDialog();
		if (targetPath == null || targetPath.trim().isEmpty()) {
			return; // Save dialog cancelled: stay in edit mode.
		}
		List<String> skipped = applySectionChanges();
		if (saveHandler != null) {
			saveHandler.accept(targetPath);
		}
		if (!skipped.isEmpty()) {
			ThemedMessageDialog.openWarning(getShell(), "Some fields not saved",
					"The following fields could not be written back to the profile and were saved unchanged:\n\n"
							+ String.join("\n", skipped));
		}
		rebaselineSections();
		setEditing(false);
	}

	/**
	 * Exports the currently displayed personalization to a JSON file, mirroring the profile editor's
	 * "File / Export profile to JSON": the perso is mapped to an export {@link Profile} and serialized
	 * to JSON (pretty-printed according to the {@code pretty_print} overlay preference). Only available
	 * outside edit mode.
	 */
	private void handleExportButton() {
		if (currentPerso == null || editing) {
			return;
		}
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.SAVE);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_JSON_EXPORT);
		fileDialog.setText("Export profile to JSON");
		fileDialog.setFilterExtensions(PersoSimFileDialog.JSON_FILTER_EXTENSIONS);
		fileDialog.setFilterNames(PersoSimFileDialog.JSON_FILTER_NAMES);
		if (!profileName.isEmpty()) {
			String base = profileName.endsWith(".perso") ? profileName.substring(0, profileName.length() - ".perso".length())
					: profileName;
			fileDialog.setFileName(base + ".json");
		}
		fileDialog.setOverwrite(true);
		String targetPath = fileDialog.openDlg();
		if (targetPath == null || targetPath.trim().isEmpty()) {
			return;
		}
		try {
			Profile profile = new ProfileMapper().mapPersoToExportProfile(currentPerso);
			String json = profile.serialize(isPrettyPrintEnabled());
			Files.write(Paths.get(targetPath), json.getBytes(StandardCharsets.UTF_8));
			ThemedMessageDialog.openInformation(getShell(), "Profile exported",
					"The profile was exported to JSON:\n\n" + targetPath);
		} catch (IOException | RuntimeException e) {
			ThemedMessageDialog.openError(getShell(), "Export failed",
					"Exporting the profile to JSON failed:\n" + e.getMessage());
		}
	}

	/** @return whether exported JSON should be pretty-printed, from the {@code pretty_print} overlay preference. */
	private boolean isPrettyPrintEnabled() {
		String cfg = ProfileHelper.getPreferenceStoreAccessorInstance()
				.get(ProfileHelper.OVERLAY_PROFILES_PREF_PRETTY_PRINT);
		return cfg != null && ("true".equalsIgnoreCase(cfg.trim()) || "yes".equalsIgnoreCase(cfg.trim()));
	}

	/**
	 * Enters or leaves edit mode. The sections themselves stay editable either way, so the first change can
	 * start edit mode. This only drives the Done button, the header, the expert sections, the export button
	 * and the edit listener. The wizard uses the latter to block the simulation while editing.
	 *
	 * @param editing whether the displayed data has unsaved changes
	 */
	private void setEditing(boolean editing) {
		if (this.editing == editing) {
			return;
		}
		this.editing = editing;
		applyExpertModeVisibility();
		setControlExcluded(editButton, !editing);
		updateEditButtonEnabled();
		updateHeaderText();
		refreshScrollMinSize();
		if (editListener != null) {
			editListener.accept(editing);
		}
	}

	/**
	 * Reacts to a change in any section: the first one starts edit mode (so no explicit "Edit" is needed),
	 * and the header's change marker follows. Reverting the last change also leaves edit mode again.
	 */
	private void handleSectionChanged() {
		// The view-only instance must never enter edit mode, not even through a section reporting itself
		// dirty.
		setEditing(editable && isDirty());
		updateHeaderText();
	}

	/**
	 * Makes the sections editable exactly while there is something to edit: on the Profile Selection instance and
	 * only while a profile is shown. Without one (no profile selected yet, "Profile from file" cancelled, a
	 * profile that failed to load) every field is read-only and greyed out like on the Simulation page, and the
	 * expert sections disable their buttons as they always did without a profile. Only a real change of that
	 * state is passed on, so loading one profile after another does not run the sections' switch again.
	 */
	private void applySectionEditability() {
		boolean shouldBeEditable = editable && currentPerso != null;
		if (sectionsEditable != null && sectionsEditable == shouldBeEditable) {
			return;
		}
		sectionsEditable = shouldBeEditable;
		if (shouldBeEditable) {
			makeSectionsEditable();
		} else {
			makeSectionsReadOnly();
		}
	}

	/** Makes every section editable. The panel is in edit mode only once something was changed. */
	private void makeSectionsEditable() {
		for (ProfileSectionPanel section : sections) {
			section.setEditing(true);
		}
	}

	/** Puts every section into its read-only state. The Simulation page's instance stays in it. */
	private void makeSectionsReadOnly() {
		for (ProfileSectionPanel section : sections) {
			section.setEditing(false);
		}
	}

	/** Validates every section (marking invalid fields). Returns {@code false} if any is invalid. */
	private boolean validateSections() {
		boolean allValid = true;
		for (ProfileSectionPanel section : sections) {
			if (!section.validate()) {
				allValid = false;
			}
		}
		return allValid;
	}

	private void revertSections() {
		for (ProfileSectionPanel section : sections) {
			section.revertChanges();
		}
	}

	private void revertInvalidSectionFields() {
		for (ProfileSectionPanel section : sections) {
			section.revertInvalidFields();
		}
	}

	private List<String> applySectionChanges() {
		List<String> skipped = new ArrayList<>();
		for (ProfileSectionPanel section : sections) {
			skipped.addAll(section.applyChangesToPerso());
		}
		return skipped;
	}

	private void rebaselineSections() {
		for (ProfileSectionPanel section : sections) {
			section.rebaseline();
		}
	}

	/** Opens a standard "Save As" file dialog for the profile and returns the chosen path (or {@code null}). */
	private String openSaveFileDialog() {
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.SAVE);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_PROFILES);
		fileDialog.setText("Save profile file");
		fileDialog.setFilterExtensions(PersoSimFileDialog.PROFILE_FILTER_EXTENSIONS);
		fileDialog.setFilterNames(PersoSimFileDialog.PROFILE_FILTER_NAMES);
		if (!profileName.isEmpty()) {
			fileDialog.setFileName(profileName);
		}
		fileDialog.setOverwrite(true);
		return fileDialog.openDlg();
	}

	/**
	 * How a profile is named wherever the application shows which one is loaded: its
	 * {@linkplain ProfileId#id() id}, followed by the file name, e.g.
	 * {@code eAT_01 (eAT_01_K-SATO.perso)}.
	 *
	 * @param profileId the profile's id, see {@link #profileNameOf(Personalization)}, may be
	 *                  {@code null} or blank
	 * @param fileName  the profile file's name, may be {@code null} or blank
	 * @return the label, or an empty string if neither part is known
	 */
	static String profileLabel(String profileId, String fileName) {
		boolean haveProfile = profileId != null && !profileId.isBlank();
		boolean haveFile = fileName != null && !fileName.isBlank();
		if (haveProfile && haveFile) {
			return profileId + " (" + fileName + ")";
		}
		if (haveProfile) {
			return profileId;
		}
		return haveFile ? fileName : "";
	}

	/**
	 * The name a loaded profile is shown under: its {@linkplain ProfileId#id() id}. The profile is known by
	 * this id everywhere else (the file's root element, its overlay, {@code loadperso}), and it is readable
	 * (`eAT_01`), whereas the class name only repeats it in Java spelling.
	 * <p>
	 * A profile this build does not know (one a user made by hand) has no id and is named by its
	 * personalization class.
	 *
	 * @param perso a loaded personalization, may be {@code null}
	 * @return its id, its class' simple name, or {@code null} while no profile is loaded
	 */
	static String profileNameOf(Personalization perso) {
		if (perso == null) {
			return null;
		}
		ProfileId profile = ProfileId.of(perso.getClass());
		return profile != null ? profile.id() : perso.getClass().getSimpleName();
	}

	/** @return the name of the shown profile, or {@code null} while none is shown */
	String shownProfileName() {
		return profileNameOf(currentPerso);
	}

	/**
	 * Updates the title: "Retrieved Data - &lt;profile id&gt; (&lt;file&gt;)" normally, or
	 * "Edit Retrieved Data - …" while editing. The suffix is omitted while nothing is known about the
	 * profile, and a trailing "*" is appended whenever any section has a change.
	 */
	private void updateHeaderText() {
		if (header == null || header.isDisposed()) {
			return;
		}
		String base = editing ? "Edit Retrieved Data" : "Retrieved Data";
		String profile = profileLabel(shownProfileName(), profileName);
		String text = profile.isEmpty() ? base : base + " - " + profile;
		if (isDirty()) {
			text += CHANGED_MARKER;
		}
		headerFullText = text;
		header.getParent().layout(true, true);
		fitHeaderToWidth();
	}

	/**
	 * Shows as much of the title as the row leaves for it, and puts what the header cannot say into the
	 * tooltip: what the shown profile is there for, plus the full title while that is shortened.
	 */
	private void fitHeaderToWidth() {
		if (header == null || header.isDisposed() || headerFullText == null) {
			return;
		}
		boolean shortened = LabelTexts.showShortened(header, headerFullText, header.getBounds().width);
		header.setToolTipText(headerTooltip(shortened ? headerFullText : null, ProfilePurpose.of(profileName)));
	}

	/**
	 * Builds the header's tooltip. It contains the purpose of the shown profile whenever one
	 * is known (the same sentence the generated profile overview prints under the profile's name), preceded
	 * by the full title if the header had to shorten it. Without either, the tooltip describes the panel.
	 *
	 * @param shortenedTitle the full title while the header shows a shortened one, else {@code null}
	 * @param purpose        the purpose of the shown profile, or {@code null} for a profile this build
	 *                       does not know (one a user made themselves)
	 * @return the tooltip text, never {@code null}
	 */
	static String headerTooltip(@Nullable String shortenedTitle, @Nullable String purpose) {
		boolean hasTitle = shortenedTitle != null && !shortenedTitle.isBlank();
		boolean hasPurpose = purpose != null && !purpose.isBlank();
		if (hasTitle && hasPurpose) {
			return shortenedTitle + "\n\n" + purpose;
		}
		if (hasPurpose) {
			return purpose;
		}
		return hasTitle ? shortenedTitle : HEADER_TOOLTIP;
	}

	/**
	 * Enables the "Done" button only while a loaded profile is being edited, the "Export to JSON" button
	 * only when a profile is loaded and edit mode is off, and the "Expert Mode" checkbox only when a profile
	 * is loaded and edit mode is off. All three are greyed out otherwise.
	 */
	private void updateEditButtonEnabled() {
		if (editButton != null && !editButton.isDisposed()) {
			editButton.setEnabled(currentPerso != null && editing);
			ThemeApplier.apply(editButton);
		}
		if (exportButton != null && !exportButton.isDisposed()) {
			exportButton.setEnabled(currentPerso != null && !editing);
			ThemeApplier.apply(exportButton);
		}
		if (expertModeCheckbox != null && !expertModeCheckbox.isDisposed()) {
			// Without a profile there is nothing the expert sections could work on.
			expertModeCheckbox.setEnabled(currentPerso != null && !editing);
		}
	}

	/** @return whether the "Expert Mode" checkbox is present and checked. */
	private boolean isExpertMode() {
		return expertModeCheckbox != null && !expertModeCheckbox.isDisposed() && expertModeCheckbox.getSelection();
	}

	/**
	 * Applies the expert-mode gating: the "Export to JSON" button is shown only in expert mode (see
	 * {@link #setExportButtonShown(boolean)} for why it never leaves the layout), and the expert sections
	 * only in expert mode. Re-lays the header and the scrolled content out afterwards.
	 */
	private void applyExpertModeVisibility() {
		boolean expert = isExpertMode();
		setExportButtonShown(expert);
		setControlExcluded(riKeyPairPanel, !expert);
		// Expert sections depend on the checkbox only: they are edit actions themselves, so requiring edit
		// mode first would leave no way to reach them now that edit mode starts with the first change.
		setControlExcluded(signatureSettingsPanel, !expert);
		setControlExcluded(trustPointsPanel, !expert);
		if (header != null && !header.isDisposed()) {
			header.getParent().layout(true, true);
		}
		refreshScrollMinSize();
	}

	/**
	 * Shows or hides the "Export to JSON" button without changing the height of the header row. A push
	 * button is taller than the title and the "Expert Mode" checkbox, so excluding the hidden button from the
	 * layout would make the row grow (on GTK) when expert mode is switched on. The hidden button therefore
	 * stays in the layout, invisible and zero pixels wide: its height still counts for the row, its width does
	 * not (the title loses only the column spacing). This also keeps the row's height when "Done" appears
	 * with edit mode.
	 *
	 * @param shown whether the button is shown
	 */
	private void setExportButtonShown(boolean shown) {
		if (exportButton == null || exportButton.isDisposed()) {
			return;
		}
		exportButton.setVisible(shown);
		if (exportButton.getLayoutData() instanceof GridData gd) {
			gd.exclude = false;
			gd.widthHint = shown ? SWT.DEFAULT : 0;
		}
	}

	/** Shows or hides a control by toggling its visibility and its {@link GridData} exclusion. */
	private static void setControlExcluded(Control control, boolean excluded) {
		if (control == null || control.isDisposed()) {
			return;
		}
		control.setVisible(!excluded);
		if (control.getLayoutData() instanceof GridData gd) {
			gd.exclude = excluded;
		}
	}
}
