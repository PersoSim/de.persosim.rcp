package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;

import de.persosim.simulator.perso.Personalization;

public class Simulation extends Composite {

	private final ProcessWizard wizard;

	/**
	 * Personalization of the currently selected profile, which drives the credential
	 * panel.
	 */

	private CredentialStatusPanel credentialStatusPanel;
	private AutoPasswordPanel autoPasswordPanel;
	private RetrievedDataPanel retrievedData;

	/**
	 * The profile whose data are currently shown in the Retrieved Data view. They are read only once
	 * per profile, see {@link #refreshCredentials()}.
	 */
	private Personalization displayedPerso;
	/**
	 * Whether {@link #displayedPerso} is what the view currently shows. Needed because "no profile" is a
	 * personalization of {@code null} as well: without this flag an invalidation followed by a selection
	 * without a profile would compare {@code null != null}, skip the update and leave the data of the
	 * previously selected profile on screen.
	 */
	private boolean displayedPersoShown;

	public Simulation(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;

		// No horizontal margin of its own (the GridLayout default is 5): the content then lines up exactly
		// with the grey boxes above/below, whose inset comes from the wizard's own margin. The vertical
		// margin stays at the default, so the spacing above/below is unchanged.
		GridLayout pageLayout = new GridLayout(1, false);
		pageLayout.marginWidth = 0;
		setLayout(pageLayout);

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		// Same left width and gap as on the Profile Selection page, so the Retrieved Data panel lands at
		// the same x and does not visually jump when switching pages.
		topLayout.horizontalSpacing = ProcessWizard.LEFT_AREA_SPACING;
		topLayout.marginWidth = ProcessWizard.PAGE_MARGIN_WIDTH;
		topLayout.marginHeight = ProcessWizard.PAGE_MARGIN_HEIGHT;
		topComposite.setLayout(topLayout);

		createLeftSide(topComposite);
		createRightSide(topComposite);
	}

	private void createLeftSide(Composite parent) {
		Composite leftContainer;
		leftContainer = new Composite(parent, SWT.NONE);
		leftContainer.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		// Stacked vertically: "Enter Password" / "Automatic Input" on top, the
		// PIN/PUK/CAN information below it.
		GridLayout leftContainerLayout = new GridLayout(1, false);
		leftContainerLayout.marginWidth = 0;
		leftContainerLayout.marginHeight = 0;
		leftContainerLayout.verticalSpacing = 20;
		leftContainer.setLayout(leftContainerLayout);

		// Password panel, at the same place as before (top of the left side).
		autoPasswordPanel = new AutoPasswordPanel(leftContainer, SWT.BORDER, wizard);
		GridData autoPasswordData = new GridData(SWT.FILL, SWT.TOP, true, false);
		autoPasswordData.widthHint = ProcessWizard.LEFT_AREA_WIDTH;
		autoPasswordPanel.setLayoutData(autoPasswordData);

		// Live PIN/CAN/PUK counter status of the running simulation (below the password panel).
		credentialStatusPanel = new CredentialStatusPanel(leftContainer, SWT.BORDER);
		GridData credentialData = new GridData(SWT.FILL, SWT.TOP, true, false);
		credentialData.widthHint = ProcessWizard.LEFT_AREA_WIDTH;
		credentialStatusPanel.setLayoutData(credentialData);
	}

	/**
	 * Creates the "Retrieved Data" panel shown right of the password/credential
	 * panels. It uses the same widget and the same size/position as the Profile
	 * Selection page so switching between the pages looks seamless.
	 */
	private void createRightSide(Composite parent) {
		retrievedData = new RetrievedDataPanel(parent, false);
		// Grab the remaining horizontal space so the panel's right edge lines up with
		// the right side of the Info button in the header above (both use margin 20).
		// Use minimumWidth (not widthHint) as the floor so grabbing can expand it.
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, true, true);
		rightData.minimumWidth = ProcessWizard.RIGHT_AREA_MIN_WIDTH; // floor width; grabs the rest
		rightData.minimumHeight = ProcessWizard.RIGHT_AREA_MIN_HEIGHT;
		retrievedData.setLayoutData(rightData);
	}

	public void updateAutoPasswordPanelStatus() {
		autoPasswordPanel.updateStatus();
	}

	/**
	 * Highlights the password field because the reader waits for a password to be entered and
	 * confirmed (flashes yellow, then stays yellow).
	 */
	public void requestPasswordAttention() {
		autoPasswordPanel.requestAttention();
	}

	/** Restores the password field's regular colour. */
	public void clearPasswordAttention() {
		autoPasswordPanel.clearAttention();
	}

	/**
	 * Shows the CHAT of the running authentication below the "Automatic Input" checkbox.
	 *
	 * @param text    the CHAT line as the reader displays it, empty where there is none
	 * @param tooltip what the line explains on hover, or {@code null}
	 */
	public void setChat(String text, String tooltip) {
		autoPasswordPanel.setChat(text, tooltip);
	}

	/** Moves keyboard focus to the password input field. */
	public void focusAutoPassword() {
		autoPasswordPanel.focusPassword();
	}

	/**
	 * Updates the password prompt label to the concrete type requested by the reader and pre-fills
	 * the input field accordingly (see {@link AutoPasswordPanel#setPrompt(String)}).
	 *
	 * @param prompt the reader's prompt text, or {@code null}/blank for the default
	 */
	public void setPasswordPrompt(String prompt) {
		autoPasswordPanel.setPrompt(prompt);
	}

	/**
	 * Clears the record of which profile's data are displayed, so the next
	 * {@link #refreshCredentials()} reads the profile data again. Called when the profile selection
	 * changes and whenever this page is opened, because the data of the selected profile may have been
	 * edited on the Profile Selection page and both pages show the same object.
	 */
	public void invalidateDisplayedData() {
		displayedPerso = null;
		displayedPersoShown = false;
	}

	/**
	 * Whether the Retrieved Data view has to be filled again. Comparing the personalizations alone is not
	 * enough: "no profile" is {@code null} on both sides, so after an invalidation a selection without a
	 * profile (a profile kind that ships none, an empty profile history list, a profile that cannot be loaded)
	 * would keep the previous profile's data on screen.
	 *
	 * @param shown     whether {@code displayed} is what the view currently shows
	 * @param displayed the personalization the view was filled with, or {@code null}
	 * @param selected  the currently selected personalization, or {@code null} for none
	 * @return whether the view has to be updated
	 */
	static boolean needsDataUpdate(boolean shown, Personalization displayed, Personalization selected) {
		return !shown || displayed != selected;
	}

	/**
	 * Refreshes the live credential-counter status of the running simulation and keeps the Retrieved
	 * Data view in sync with the selected profile.
	 */
	public void refreshCredentials() {
		refreshCredentials(false);
	}

	/**
	 * The same, for a change a command caused (a profile loaded by the PersoSimController): nothing it finds
	 * opens a dialog then, it goes to the log.
	 *
	 * @param causedByCommand whether a command caused the change
	 */
	public void refreshCredentials(boolean causedByCommand) {
		Personalization perso = wizard.getSelectedPerso();
		if (credentialStatusPanel != null && !credentialStatusPanel.isDisposed()) {
			// The perso decides whether anything is shown at all. The name is only used in the warning.
			credentialStatusPanel.setPerso(perso);
			// Before the start the running card is the application's default profile, not the selected one,
			// so the counters have to come from the profile until the simulation really runs.
			credentialStatusPanel.setSimulationRunning(wizard.isSimulationRunning());
			credentialStatusPanel.refresh(causedByCommand);
		}
		if (autoPasswordPanel != null && !autoPasswordPanel.isDisposed()) {
			// The same path a regular start takes: without a profile the field is emptied, with one it is
			// filled again (only while it is empty). Clearing alone left the field empty after "Profile from
			// file" + Cancel, even once a profile had been selected again.
			autoPasswordPanel.updateStatus();
		}
		if (retrievedData != null && !retrievedData.isDisposed()) {
			// Keep the Retrieved Data view in sync with the selected profile (null clears it),
			// including the profile name shown in its header. Read again whenever the view does not
			// already show this personalization. The page switch invalidates first, so an edit made on
			// the Profile Selection page arrives here. Reading is not restricted: the simulator gets a
			// deep copy, so only that copy leaves the personalization phase and enforces the files'
			// reading conditions, and the wizard's own instance stays readable.
			// The credential status above is refreshed every time, since those are the live values.
			if (needsDataUpdate(displayedPersoShown, displayedPerso, perso)) {
				retrievedData.update(perso);
				displayedPerso = perso;
				displayedPersoShown = true;
			}
			retrievedData.setProfileName(perso == null ? null : wizard.getSelectedProfileName());
		}
	}

}
