package de.persosim.rcp.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.cardobjects.TrustPointCardObject;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

/**
 * Section for the CVCA trust anchor (TA trust point, {@link TerminalType#AT}) of a profile. It shows
 * the current trust anchor (its certificate holder reference), lets the user pick one of the already
 * imported CVCA certificates from the trust-anchors store, and import further {@code *.cvcert} files
 * into that store. Assigning a certificate replaces the profile's current trust anchor.
 * <p>
 * Framed as an SWT {@link Group} titled "Trust Point". As a {@link ProfileSectionPanel} it is an
 * expert edit action, shown by the enclosing {@link RetrievedDataPanel} only while in edit mode and
 * with the "Expert Mode" checkbox checked. Selecting/importing applies the anchor to the in-memory
 * perso immediately and reports dirty; "Done" then saves the profile. "Cancel"/undo restores the
 * originally loaded trust anchor.
 */
public class TrustPointsPanel extends Composite implements ProfileSectionPanel {
	private static final String ERROR_TITLE = "Error";


	private static final String TRUST_POINT_TITLE = "Trust Point";
	private static final String CURRENT_ANCHOR_LABEL = "Current trust anchor:";
	private static final String CHANGED_MARKER = " *";
	/** Shown for the current anchor when the profile has no trust point. */
	private static final String NONE = "<none>";

	private Personalization perso;
	private boolean editing;
	private boolean dirty;
	private Runnable changeListener;
	/** The trust-anchor certificate bytes as loaded, used to detect changes and to restore on revert. */
	private byte[] baselineCert;

	private final Group frame;
	private final Label currentAnchorLabel;
	private final Text currentAnchorText;
	private final Combo certCombo;
	private final Button importButton;
	private final Button saveButton;
	/** The store files backing {@link #certCombo} (parallel to its items). */
	private final List<Path> storeFiles = new ArrayList<>();

	public TrustPointsPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText(TRUST_POINT_TITLE);
		frame.setToolTipText("The CVCA root certificate used as trust anchor for Terminal Authentication");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "trustPointTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 8;
		frame.setLayout(frameLayout);

		// Current trust anchor (read-only): the certificate holder reference of the current CVCA cert.
		currentAnchorLabel = new Label(frame, SWT.NONE);
		currentAnchorLabel.setText(CURRENT_ANCHOR_LABEL);
		currentAnchorLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		currentAnchorLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		currentAnchorText = new Text(frame, SWT.BORDER | SWT.READ_ONLY);
		// The anchor is picked from the list below or imported, never typed in here.
		ValidatedInput.applyFieldColours(currentAnchorText, false);
		currentAnchorText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		// Selection row: the dropdown of already-imported CVCA certificates plus Import / Save buttons.
		Label availableLabel = new Label(frame, SWT.NONE);
		availableLabel.setText("Available trust anchors:");
		availableLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		availableLabel.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		Composite row = new Composite(frame, SWT.NONE);
		row.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		row.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		GridLayout rowLayout = new GridLayout(3, false);
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		rowLayout.horizontalSpacing = 6;
		row.setLayout(rowLayout);

		certCombo = new Combo(row, SWT.DROP_DOWN | SWT.READ_ONLY);
		certCombo.setToolTipText("Pick a trust anchor from the imported CVCA certificates");
		certCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		certCombo.addListener(SWT.Selection, e -> onCertSelected());

		importButton = new Button(row, SWT.PUSH);
		importButton.setText("Import…");
		importButton.setToolTipText("Import a CVCA certificate (*.cvcert) into the trust-anchors store and assign it");
		importButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		importButton.addListener(SWT.Selection, e -> onImport());

		saveButton = new Button(row, SWT.PUSH);
		saveButton.setText("Save current…");
		saveButton.setToolTipText("Save the current trust anchor to a *.cvcert file");
		saveButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		saveButton.addListener(SWT.Selection, e -> onSaveCurrent());

		update(null);
		setEditing(false);
	}

	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	@Override
	public void update(Personalization perso) {
		this.perso = perso;
		baselineCert = currentCertBytes();
		dirty = false;
		refreshCertList();
		refreshCurrentAnchor();
		updateChangeMarkers();
		updateEnablement();
	}

	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		// Re-read the store and the live anchor whenever the panel opens for editing, so it always
		// reflects the currently edited personalization.
		if (editing) {
			refreshCertList();
			refreshCurrentAnchor();
		}
		updateEnablement();
	}

	@Override
	public boolean isDirty() {
		return dirty;
	}

	@Override
	public boolean validate() {
		return true; // the anchor is validated (parsed) on selection/import
	}

	@Override
	public void revertChanges() {
		if (baselineCert != null && perso != null) {
			PersonalizationHelper.setTrustPointCertificate(perso, TerminalType.AT, baselineCert);
		}
		dirty = false;
		refreshCurrentAnchor();
		updateChangeMarkers();
	}

	@Override
	public void revertInvalidFields() {
		// nothing can be invalid here
	}

	@Override
	public List<String> applyChangesToPerso() {
		// The selected/imported anchor is already set on the perso, so there is nothing to write here.
		return Collections.emptyList();
	}

	@Override
	public void rebaseline() {
		baselineCert = currentCertBytes();
		dirty = false;
		updateChangeMarkers();
	}

	/** @return the current AT trust-anchor certificate bytes of the perso, or {@code null} if none. */
	private byte[] currentCertBytes() {
		if (perso == null) {
			return null;
		}
		TrustPointCardObject trustPoint = PersonalizationHelper.getTrustPoint(perso, TerminalType.AT);
		if (trustPoint == null || trustPoint.getCurrentCertificate() == null) {
			return null;
		}
		return trustPoint.getCurrentCertificate().getEncoded().toByteArray();
	}

	/** Re-reads the trust-anchors store directory into the dropdown. */
	private void refreshCertList() {
		certCombo.removeAll();
		storeFiles.clear();
		Path dir = ProfileHelper.getRootPathTrustAnchors();
		if (dir == null) {
			return;
		}
		try (Stream<Path> stream = Files.list(dir)) {
			stream.filter(Files::isRegularFile)
					.filter(p -> p.getFileName().toString().toLowerCase().endsWith(ProfileHelper.TRUSTANCHOR_FILE_SUFFIX))
					// The natural Path order ignores case on Windows only, so the list would differ per system.
					.sorted(ProfileSelection.PROFILE_ORDER)
					.forEach(p -> {
						storeFiles.add(p);
						certCombo.add(p.getFileName().toString());
					});
		} catch (IOException e) {
			// leave the dropdown empty on error
			BasicLogger.logException(TrustPointsPanel.class, "The stored trust anchors could not be listed", e, LogLevel.WARN);
		}
	}

	/**
	 * Shows the current trust anchor of the loaded/edited personalization: the certificate holder
	 * reference of its current AT trust-point certificate, unformatted (e.g. {@code DETESTeID00005},
	 * matching the {@code *.cvcert} file naming), or {@link #NONE} if the profile has no trust point.
	 */
	private void refreshCurrentAnchor() {
		if (currentAnchorText == null || currentAnchorText.isDisposed()) {
			return;
		}
		String display = NONE;
		if (perso != null) {
			TrustPointCardObject trustPoint = PersonalizationHelper.getTrustPoint(perso, TerminalType.AT);
			if (trustPoint != null && trustPoint.getCurrentCertificate() != null) {
				display = trustPoint.getCurrentCertificate().getCertificateHolderReference().toUnformattedString();
			}
		}
		currentAnchorText.setText(display);
		currentAnchorText.setToolTipText(NONE.equals(display) ? null : display);
	}

	/** Assigns the dropdown-selected stored certificate as the profile's trust anchor. */
	private void onCertSelected() {
		int index = certCombo.getSelectionIndex();
		if (index < 0 || index >= storeFiles.size() || perso == null) {
			return;
		}
		try {
			byte[] data = Files.readAllBytes(storeFiles.get(index));
			if (!PersonalizationHelper.setTrustPointCertificate(perso, TerminalType.AT, data)) {
				ThemedMessageDialog.openError(getShell(), "Invalid certificate",
						"The selected file is not a valid CVCA certificate.");
				return;
			}
			dirty = true;
			refreshCurrentAnchor();
			updateChangeMarkers();
			notifyChange();
		} catch (IOException e) {
			BasicLogger.logException(TrustPointsPanel.class, "The selected certificate file could not be read", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), ERROR_TITLE, "The selected certificate file could not be read.");
		}
	}

	/** Imports a CVCA certificate file into the store and assigns it as the trust anchor. */
	private void onImport() {
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.OPEN);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_TRUST_POINTS);
		fileDialog.setText("Import CVCA certificate");
		fileDialog.setFilterExtensions(new String[] { "*.cvcert", PersoSimFileDialog.ALL_FILES_PATTERN });
		fileDialog.setFilterNames(new String[] { "CV certificate files (*.cvcert)", PersoSimFileDialog.ALL_FILES_NAME });
		String selection = fileDialog.openDlg();
		if (selection == null) {
			return;
		}
		Path dir = ProfileHelper.getRootPathTrustAnchors();
		if (dir == null) {
			ThemedMessageDialog.openError(getShell(), "No store", "The trust-anchors directory is not available.");
			return;
		}
		try {
			byte[] data = Files.readAllBytes(Paths.get(selection));
			if (PersonalizationHelper.parseCvca(data) == null) {
				ThemedMessageDialog.openError(getShell(), "Invalid certificate",
						"The selected file is not a valid CVCA certificate.");
				return;
			}
			String name = Paths.get(selection).getFileName().toString();
			if (!name.toLowerCase().endsWith(ProfileHelper.TRUSTANCHOR_FILE_SUFFIX)) {
				name = name + ProfileHelper.TRUSTANCHOR_FILE_SUFFIX;
			}
			Files.write(dir.resolve(name), data);
			refreshCertList();
			selectComboByName(name);
			onCertSelected(); // assign the freshly imported anchor
		} catch (IOException e) {
			BasicLogger.logException(TrustPointsPanel.class, "The certificate could not be imported", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), ERROR_TITLE, "The certificate could not be imported.");
		}
	}

	/** Saves the current trust anchor to a chosen {@code *.cvcert} file. */
	private void onSaveCurrent() {
		byte[] data = currentCertBytes();
		if (data == null) {
			ThemedMessageDialog.openWarning(getShell(), "No trust anchor", "This profile has no trust anchor to save.");
			return;
		}
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.SAVE);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_TRUST_POINTS);
		fileDialog.setText("Save trust anchor");
		fileDialog.setFilterExtensions(new String[] { "*.cvcert", PersoSimFileDialog.ALL_FILES_PATTERN });
		fileDialog.setFilterNames(new String[] { "CV certificate files (*.cvcert)", PersoSimFileDialog.ALL_FILES_NAME });
		fileDialog.setOverwrite(true);
		String selection = fileDialog.openDlg();
		if (selection == null) {
			return;
		}
		try {
			Files.write(Paths.get(selection), data);
		} catch (IOException e) {
			BasicLogger.logException(TrustPointsPanel.class, "The trust anchor could not be saved", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), ERROR_TITLE, "The trust anchor could not be saved.");
		}
	}

	private void selectComboByName(String name) {
		for (int i = 0; i < storeFiles.size(); i++) {
			if (storeFiles.get(i).getFileName().toString().equals(name)) {
				certCombo.select(i);
				return;
			}
		}
	}

	private void updateEnablement() {
		boolean canEdit = editing && perso != null;
		certCombo.setEnabled(canEdit && certCombo.getItemCount() > 0);
		importButton.setEnabled(canEdit);
		saveButton.setEnabled(canEdit);
	}

	/**
	 * Marks the "Current trust anchor" label and the "Trust Point" group title with a "*" while the
	 * trust anchor was changed since it was loaded (analogous to the other panels).
	 */
	private void updateChangeMarkers() {
		if (currentAnchorLabel != null && !currentAnchorLabel.isDisposed()) {
			currentAnchorLabel.setText(CURRENT_ANCHOR_LABEL + (dirty ? CHANGED_MARKER : ""));
		}
		if (frame != null && !frame.isDisposed()) {
			frame.setText(dirty ? TRUST_POINT_TITLE + CHANGED_MARKER : TRUST_POINT_TITLE);
		}
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
	}
}
