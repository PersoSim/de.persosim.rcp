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
	 * @return {@code true} if the Standard Reader is selected (i.e. the password
	 *         panel is active) but no password has been entered yet.
	 */
	public boolean isStandardReaderPasswordMissing() {
		return autoPasswordPanel.isPasswordMissing();
	}

	/**
	 * Moves keyboard focus to the password input field.
	 */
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
	 * Clears the note which profile's data are on display, so the next
	 * {@link #refreshCredentials()} reads the profile data again. Called when the profile selection
	 * changed.
	 */
	public void invalidateDisplayedData() {
		displayedPerso = null;
	}

	/**
	 * Refreshes the live credential-counter status of the running simulation and keeps the Retrieved
	 * Data view in sync with the selected profile.
	 */
	public void refreshCredentials() {
		Personalization perso = wizard.getSelectedPerso();
		if (credentialStatusPanel != null && !credentialStatusPanel.isDisposed()) {
			// The perso decides whether anything is shown at all. The name is only used in the warning.
			credentialStatusPanel.setPerso(perso);
			credentialStatusPanel.setProfileName(perso == null ? null : wizard.getSelectedProfileName());
			credentialStatusPanel.refresh();
		}
		if (perso == null && autoPasswordPanel != null && !autoPasswordPanel.isDisposed()) {
			autoPasswordPanel.clearPassword();
		}
		if (retrievedData != null && !retrievedData.isDisposed()) {
			// Keep the Retrieved Data view in sync with the selected profile (null clears it),
			// including the profile name shown in its header. The profile data are read only once per
			// selected profile: once it is loaded into the running simulator, its object tree
			// enforces the files' reading conditions, so a re-read would blank every protected data
			// group. The credential status above is refreshed every time, since those are the live values.
			if (perso != displayedPerso) {
				retrievedData.update(perso);
				displayedPerso = perso;
			}
			retrievedData.setProfileName(perso == null ? null : wizard.getSelectedProfileName());
		}
	}

}
