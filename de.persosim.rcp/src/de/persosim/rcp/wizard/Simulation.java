package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.KeyListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.driver.connector.ui.parts.PasswordModelProvider;
import de.persosim.rcp.utils.PreferencesHelper;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.protocols.Tr03110;

public class Simulation extends Composite {

	private static final String DEFAULT_PASSWORD_PROMPT = "Enter Password:";

	private final ProcessWizard wizard;

	/** Personalization of the currently selected profile, which drives the credential panel. */
	private Personalization perso;

	private Composite leftContainer;
	private Composite credentialPanel;
	private Composite autoPasswordPanel;
	private RetrievedDataPanel retrievedData;

	private Text pinText;
	private Text pukText;
	private Text canText;

	private Text pinRetriesText;
	private Text pukRetriesText;
	private Text canRetriesText;

	private Text profileSelectedText;
	private Text technologySelectedText;

	private Label autoPasswordLabel;
	private Text autoPasswordText;
	private Button autoPasswordOkButton;
	private Button autoPasswordCheckbox;

	public Simulation(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;

		setLayout(new GridLayout(1, false));

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		// Spacing chosen so the Retrieved Data panel lands at the same x as on the
		// Profile Selection page (margin 20 + left 380 + spacing 20 == 20 + 300 + 100),
		// so it does not visually jump when switching pages.
		topLayout.horizontalSpacing = 20;
		topLayout.marginWidth = 20;
		topLayout.marginHeight = 20;
		topComposite.setLayout(topLayout);

		createLeftSide(topComposite);
		createRightSide(topComposite);
	}

	private void createLeftSide(Composite parent) {
		leftContainer = new Composite(parent, SWT.NONE);
		leftContainer.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		// Stacked vertically: "Enter Password" / "Automatic Input" on top, the
		// PIN/PUK/CAN information below it.
		GridLayout leftContainerLayout = new GridLayout(1, false);
		leftContainerLayout.marginWidth = 0;
		leftContainerLayout.marginHeight = 0;
		leftContainerLayout.verticalSpacing = 20;
		leftContainer.setLayout(leftContainerLayout);

		createAutoPasswordPanel(leftContainer);
		updateAutoPasswordPanelStatus();
		createCredentialPanel(leftContainer);
	}

	/**
	 * Creates the "Retrieved Data" panel shown right of the password/credential
	 * panels. It uses the same widget and the same size/position as the Profile
	 * Selection page so switching between the pages looks seamless.
	 */
	private void createRightSide(Composite parent) {
		retrievedData = new RetrievedDataPanel(parent);
		// Grab the remaining horizontal space so the panel's right edge lines up with
		// the right side of the Info button in the header above (both use margin 20).
		// Use minimumWidth (not widthHint) as the floor so grabbing can expand it.
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, true, false);
		rightData.minimumWidth = 560; // floor width; grabs the rest
		rightData.heightHint = 350;
		rightData.minimumHeight = 350;
		retrievedData.setLayoutData(rightData);
	}

	private void createAutoPasswordPanel(Composite parent) {
		autoPasswordPanel = new Composite(parent, SWT.BORDER);
		GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
		data.widthHint = 380;
		autoPasswordPanel.setLayoutData(data);
		autoPasswordPanel.setLayout(new GridLayout(1, false));
		autoPasswordPanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 15;
		layout.marginHeight = 15;
		layout.verticalSpacing = 10;
		autoPasswordPanel.setLayout(layout);

		autoPasswordLabel = new Label(autoPasswordPanel, SWT.NONE);
		autoPasswordLabel.setText(DEFAULT_PASSWORD_PROMPT);
		autoPasswordLabel.setToolTipText("Enter the appropriate password (PIN, PUK, or CAN) for automatic input.");

		// Row holding the password input field and an OK button to confirm and
		// submit the entered value to the running process.
		Composite inputRow = new Composite(autoPasswordPanel, SWT.NONE);
		inputRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		GridLayout inputLayout = new GridLayout(2, false);
		inputLayout.marginWidth = 0;
		inputLayout.marginHeight = 0;
		inputLayout.horizontalSpacing = 10;
		inputRow.setLayout(inputLayout);

		autoPasswordText = new Text(inputRow, SWT.BORDER);
		autoPasswordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		autoPasswordText.setToolTipText("Context-related password value (PIN, PUK, or CAN).");
		// Prefill at start with the password persisted in the preferences (nodePwd/0).
		String savedPassword = PasswordModelProvider.getInstance().getAutoPassword();
		if (savedPassword != null) {
			autoPasswordText.setText(savedPassword);
		}
		// Persist the password on every keyboard input, creating/updating nodePwd/0.
		autoPasswordText.addKeyListener(KeyListener.keyReleasedAdapter(e -> persistAutoPassword()));
		// Allow confirming with the Enter key as well as the OK button.
		autoPasswordText.addSelectionListener(SelectionListener.widgetDefaultSelectedAdapter(e -> submitAutoPassword()));

		autoPasswordOkButton = new Button(inputRow, SWT.PUSH);
		autoPasswordOkButton.setText("OK");
		GridData okData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
		okData.widthHint = 60;
		autoPasswordOkButton.setLayoutData(okData);
		autoPasswordOkButton.setToolTipText("Confirm the entered password and submit it to the running simulation.");
		autoPasswordOkButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> submitAutoPassword()));

		autoPasswordCheckbox = new Button(autoPasswordPanel, SWT.CHECK);
		autoPasswordCheckbox.setText("Automatic Input   "); // SWT-CHECK-Button-Clipping-Bug: do not remove trailing spaces!
		autoPasswordCheckbox.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		autoPasswordCheckbox.setToolTipText("Enable automatic input of the appropriate password (PIN, PUK, or CAN).");
	}

	public void updateAutoPasswordPanelStatus() {
		PreferenceConstants.ReaderType lastReaderType = PreferencesHelper.getReaderType();
		if (PreferenceConstants.ReaderType.STANDARD.equals(lastReaderType)) {
			// Activate Panel
			autoPasswordPanel.setEnabled(true);
			autoPasswordText.setEnabled(true);
			autoPasswordOkButton.setEnabled(true);
			autoPasswordCheckbox.setEnabled(true);
			autoPasswordCheckbox.setGrayed(false);

			for (var child : autoPasswordPanel.getChildren()) {
				if (child instanceof Label label) {
					label.setEnabled(true);
				}
			}
		} else {
			// Deactivate Panel and all Components
			autoPasswordPanel.setEnabled(false);
			autoPasswordText.setEnabled(false);
			autoPasswordOkButton.setEnabled(false);
			autoPasswordCheckbox.setEnabled(false);
			autoPasswordCheckbox.setGrayed(true);
			autoPasswordCheckbox.setSelection(false);
			autoPasswordText.setText("");

			// Optional: Grey label
			for (var child : autoPasswordPanel.getChildren()) {
				if (child instanceof Label label) {
					label.setEnabled(false);
				}
			}
		}
	}

	/**
	 * @return {@code true} if the Standard Reader is selected (i.e. the password
	 *         panel is active) but no password has been entered yet.
	 */
	public boolean isStandardReaderPasswordMissing() {
		return PreferenceConstants.ReaderType.STANDARD.equals(PreferencesHelper.getReaderType())
				&& autoPasswordText.getText().trim().isEmpty();
	}

	/**
	 * Moves keyboard focus to the password input field.
	 */
	public void focusAutoPassword() {
		if (autoPasswordText != null && !autoPasswordText.isDisposed()) {
			autoPasswordText.setFocus();
		}
	}

	/**
	 * Confirms the password currently entered in the input field and forwards it to
	 * the running process so the blocked PIN/CAN/PUK request can complete. A blank
	 * value is ignored.
	 */
	private void submitAutoPassword() {
		if (autoPasswordText == null || autoPasswordText.isDisposed()) {
			return;
		}
		String value = autoPasswordText.getText().trim();
		if (value.isEmpty()) {
			return;
		}
		// Persist the password (nodePwd/0) so it is restored on the next start.
		persistAutoPassword();
		wizard.submitStandardReaderPassword(value);
	}

	/**
	 * Writes the current password field content to the preferences as
	 * {@code nodePwd/0}, creating the {@code de.persosim.driver.connector.ui.prefs}
	 * file on first write. Triggered on every keyboard input in the field.
	 */
	private void persistAutoPassword() {
		if (autoPasswordText == null || autoPasswordText.isDisposed()) {
			return;
		}
		PasswordModelProvider.getInstance().saveAutoPassword(autoPasswordText.getText().trim());
	}

	/**
	 * Updates the password prompt label to the concrete type requested by the
	 * reader (e.g. "Enter PIN" / "Enter CAN" / "Enter PUK"). Falls back to the
	 * generic prompt when none is given. Also pre-fills the input field with the
	 * matching PIN/CAN/PUK value read from the selected personalization.
	 *
	 * @param prompt the reader's prompt text, or {@code null}/blank for the default
	 */
	public void setPasswordPrompt(String prompt) {
		if (autoPasswordLabel == null || autoPasswordLabel.isDisposed()) {
			return;
		}
		autoPasswordLabel.setText(prompt == null || prompt.isBlank() ? DEFAULT_PASSWORD_PROMPT : prompt);
		autoPasswordLabel.getParent().layout(true, true);
		prefillPasswordValue(prompt);
	}

	/**
	 * Pre-fills the input field with the PIN/CAN/PUK value of the selected
	 * personalization that matches the requested prompt. Only applies when
	 * "Automatic Input" is checked. No-op when no profile is selected, the prompt
	 * type cannot be determined, the value is unavailable, or a Change PIN process
	 * is in progress (the user is dealing with a new PIN, so the stored value must
	 * never be filled in).
	 *
	 * @param prompt the reader's prompt text, e.g. "Enter PIN" / "Enter CAN" / "Enter PUK"
	 */
	private void prefillPasswordValue(String prompt) {
		// Reset any pending automatic answer. It is re-armed below only when applicable.
		wizard.getReaderPart().setAutomaticPassword(null);
		if (autoPasswordText == null || autoPasswordText.isDisposed() || perso == null || prompt == null) {
			return;
		}
		if (autoPasswordCheckbox == null || autoPasswordCheckbox.isDisposed() || !autoPasswordCheckbox.getSelection()) {
			return;
		}
		// Never pre-fill anything during a Change PIN process: the PIN Management CHAT
		// (current-PIN entry) is detected via the reader, the new-PIN prompts via "NEW".
		if (wizard.isPinManagementRequested()) {
			return;
		}
		String upper = prompt.toUpperCase();
		if (upper.contains("NEW")) {
			return;
		}
		Byte passwordId = null;
		if (upper.contains("PIN")) {
			passwordId = Tr03110.ID_PIN;
		} else if (upper.contains("CAN")) {
			passwordId = Tr03110.ID_CAN;
		} else if (upper.contains("PUK")) {
			passwordId = Tr03110.ID_PUK;
		}
		if (passwordId == null) {
			return;
		}
		String value = PersonalizationHelper.getPasswordFromMasterFile(perso, passwordId);
		if (value != null) {
			autoPasswordText.setText(value);
			// Automatic Input + verify: provide the value so getPin() returns it directly,
			// without the user pressing OK (same behaviour for Remote IFD and Virtual PCSC).
			wizard.getReaderPart().setAutomaticPassword(value);
		}
	}

	private void createCredentialPanel(Composite parent) {
		credentialPanel = new Composite(parent, SWT.BORDER);
		GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
		data.widthHint = 380;
		credentialPanel.setLayoutData(data);
		credentialPanel.setLayout(new GridLayout(1, false));
		credentialPanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "leftPanel");

		GridLayout layout = new GridLayout(1, false);
		layout.verticalSpacing = 20;
		layout.marginWidth = 15;
		layout.marginHeight = 15;
		credentialPanel.setLayout(layout);

		refreshCredentialRows();
	}

	/**
	 * Pulls the currently selected personalization from the Profile Selection page
	 * and rebuilds the credential panel so the displayed PIN/CAN/PUK values and
	 * retry counters always reflect the selected profile.
	 */
	public void refreshCredentials() {
		perso = wizard.getSelectedPerso();
		refreshCredentialRows();
		if (retrievedData != null && !retrievedData.isDisposed()) {
			// Keep the Retrieved Data view in sync with the selected profile
			// (null clears it).
			retrievedData.update(perso);
		}
	}

	/**
	 * (Re)builds the PIN/CAN/PUK rows from {@link #perso}. When no profile is
	 * selected ({@code perso == null}) the rows show "&lt;not set&gt;".
	 */
	private void refreshCredentialRows() {
		if (credentialPanel == null || credentialPanel.isDisposed()) {
			return;
		}
		for (var child : credentialPanel.getChildren()) {
			child.dispose();
		}
		if (perso == null) {
			createCredentialRow(credentialPanel, "PIN:", null, null);
			createCredentialRow(credentialPanel, "CAN:", null, null);
			createCredentialRow(credentialPanel, "PUK:", null, null);
		} else {
			createCredentialRow(credentialPanel, "PIN:", PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_PIN), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));
			createCredentialRow(credentialPanel, "CAN:", PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_CAN), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_CAN));
			createCredentialRow(credentialPanel, "PUK:", PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_PUK), PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PUK));
		}
		credentialPanel.layout(true, true);
	}

	private void createCredentialRow(Composite parent, String name, String value, Integer retryCount) {
		Composite row = new Composite(parent, SWT.NONE);
		row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout rowLayout = new GridLayout(2, false);
		rowLayout.horizontalSpacing = 20;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		row.setLayout(rowLayout);

		Composite valueBox = new Composite(row, SWT.NONE);
		valueBox.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout valueLayout = new GridLayout(1, false);
		valueLayout.marginWidth = 0;
		valueLayout.marginHeight = 0;
		valueLayout.verticalSpacing = 4;
		valueBox.setLayout(valueLayout);

		Label valueLabel = new Label(valueBox, SWT.NONE);
		valueLabel.setText(name);
		valueLabel.setToolTipText(name + " value.");

		Text valueText = new Text(valueBox, SWT.BORDER | SWT.READ_ONLY);
		if (value == null)
			value = "<not set>";
		valueText.setText(value);
		valueText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		valueText.setToolTipText(name + " value: " + value);

		Composite retryBox = new Composite(row, SWT.NONE);
		GridData retryBoxData = new GridData(SWT.LEFT, SWT.TOP, false, false);
		retryBoxData.widthHint = 100;
		retryBox.setLayoutData(retryBoxData);

		GridLayout retryLayout = new GridLayout(1, false);
		retryLayout.marginWidth = 0;
		retryLayout.marginHeight = 0;
		retryLayout.verticalSpacing = 4;
		retryBox.setLayout(retryLayout);

		Label retryLabel = new Label(retryBox, SWT.NONE);

		Text retryText = new Text(retryBox, SWT.BORDER | SWT.READ_ONLY);
		String retries;
		if (retryCount == null)
			retries = "<not set>";
		else
			retries = Integer.toString(retryCount);
		retryText.setText(retries);
		GridData retryTextData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		retryTextData.widthHint = 60;
		retryText.setLayoutData(retryTextData);
		retryText.setToolTipText("Remaining retries: " + retries);

		if ("PIN:".equals(name)) {
			retryLabel.setText("Retries left:");
			retryLabel.setToolTipText("Number of remaining attempts to reset the PIN retry counter.");
			pinText = valueText;
			pinRetriesText = retryText;
		} else if ("CAN:".equals(name)) {
			retryLabel.setText("Reset Count:");
			retryLabel.setToolTipText("Number of remaining attempts.");
			canText = valueText;
			canRetriesText = retryText;
		} else if ("PUK:".equals(name)) {
			retryLabel.setText("Reset Count:");
			retryLabel.setToolTipText("Number of remaining attempts to reset the PIN retry counter.");
			pukText = valueText;
			pukRetriesText = retryText;
		}

		retryLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
	}
}