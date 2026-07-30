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

/**
 * Panel on the Simulation page for entering the password (PIN / CAN / PUK) required by the Standard
 * Reader, with an "Automatic Input" option. The panel is only active for the Standard Reader. It
 * persists the entered value in the preferences and can pre-fill the value from the selected
 * personalization.
 * <p>
 * Extracted from {@code Simulation} into its own widget. It is created and positioned by
 * {@code Simulation} at the same place (top of the left side).
 */
public class AutoPasswordPanel extends Composite {

	private static final String DEFAULT_PASSWORD_PROMPT = "Enter Password:";

	private final ProcessWizard wizard;

	/** Holds all controls. A plain {@link Composite} so the {@code rightPanel} CSS class applies. */
	private Composite content;
	private Label promptLabel;
	private Text passwordText;
	private Button okButton;
	private Button automaticInputCheckbox;

	/**
	 * @param parent the parent composite
	 * @param style  the SWT style (e.g. {@link SWT#BORDER})
	 * @param wizard the enclosing wizard, used to submit the password and access the reader/profile
	 */
	public AutoPasswordPanel(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		// The e4 CSS engine matches element names against the widget's own class, so a Composite
		// *subclass* is not matched by "Composite.rightPanel" - hence a plain Composite carries the
		// panel background, filling this panel (which itself has no margins).
		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		content = new Composite(this, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 15;
		layout.marginHeight = 15;
		layout.verticalSpacing = 10;
		content.setLayout(layout);

		promptLabel = new Label(content, SWT.NONE);
		promptLabel.setText(DEFAULT_PASSWORD_PROMPT);
		promptLabel.setToolTipText("Enter the appropriate password (PIN, PUK, or CAN) for automatic input.");

		// Row holding the password input field and an OK button to confirm and
		// submit the entered value to the running process.
		Composite inputRow = new Composite(content, SWT.NONE);
		// Same CSS class as the panel itself, so the row does not show up as a lighter block.
		inputRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		inputRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		GridLayout inputLayout = new GridLayout(2, false);
		inputLayout.marginWidth = 0;
		inputLayout.marginHeight = 0;
		inputLayout.horizontalSpacing = 10;
		inputRow.setLayout(inputLayout);

		passwordText = new Text(inputRow, SWT.BORDER);
		passwordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		passwordText.setToolTipText("Context-related password value (PIN, PUK, or CAN).");
		// Prefill at start with the password persisted in the preferences (nodePwd/0).
		String savedPassword = PasswordModelProvider.getInstance().getAutoPassword();
		if (savedPassword != null) {
			passwordText.setText(savedPassword);
		}
		// Persist the password on every keyboard input, creating/updating nodePwd/0.
		passwordText.addKeyListener(KeyListener.keyReleasedAdapter(e -> persist()));
		// Allow confirming with the Enter key as well as the OK button.
		passwordText.addSelectionListener(SelectionListener.widgetDefaultSelectedAdapter(e -> submit()));

		okButton = new Button(inputRow, SWT.PUSH);
		okButton.setText("OK");
		GridData okData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
		okData.widthHint = 60;
		okButton.setLayoutData(okData);
		okButton.setToolTipText("Confirm the entered password and submit it to the running simulation.");
		okButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> submit()));

		automaticInputCheckbox = new Button(content, SWT.CHECK);
		automaticInputCheckbox.setText("Automatic Input   "); // SWT-CHECK-Button-Clipping-Bug: do not remove trailing
																// spaces!
		automaticInputCheckbox.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		automaticInputCheckbox
				.setToolTipText("Enable automatic input of the appropriate password (PIN, PUK, or CAN).");

		updateStatus();
	}

	/**
	 * Empties the password field (and drops a pending automatic answer). Used when no profile is
	 * selected, since there is then nothing to authenticate against. The value persisted in the preferences
	 * is left alone, so it comes back with the next profile.
	 */
	public void clearPassword() {
		if (passwordText != null && !passwordText.isDisposed()) {
			passwordText.setText("");
		}
		wizard.getReaderPart().setAutomaticPassword(null);
	}

	/**
	 * Enables the panel and its controls only for the Standard Reader, otherwise disables and
	 * clears them.
	 */
	public void updateStatus() {
		PreferenceConstants.ReaderType lastReaderType = PreferencesHelper.getReaderType();
		if (PreferenceConstants.ReaderType.STANDARD.equals(lastReaderType)) {
			// Activate Panel
			setEnabled(true);
			passwordText.setEnabled(true);
			okButton.setEnabled(true);
			automaticInputCheckbox.setEnabled(true);
			automaticInputCheckbox.setGrayed(false);
			if (wizard.getSelectedPerso() == null) {
				// Without a profile the field has to stay empty.
				clearPassword();
			}

			for (var child : content.getChildren()) {
				if (child instanceof Label label) {
					label.setEnabled(true);
				}
			}
		} else {
			// Deactivate Panel and all Components
			setEnabled(false);
			passwordText.setEnabled(false);
			okButton.setEnabled(false);
			automaticInputCheckbox.setEnabled(false);
			automaticInputCheckbox.setGrayed(true);
			automaticInputCheckbox.setSelection(false);
			passwordText.setText("");

			// Optional: Grey label
			for (var child : content.getChildren()) {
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
	public boolean isPasswordMissing() {
		return PreferenceConstants.ReaderType.STANDARD.equals(PreferencesHelper.getReaderType())
				&& passwordText.getText().trim().isEmpty();
	}

	/**
	 * Moves keyboard focus to the password input field.
	 */
	public void focusPassword() {
		if (passwordText != null && !passwordText.isDisposed()) {
			passwordText.setFocus();
		}
	}

	/**
	 * Updates the password prompt label to the concrete type requested by the
	 * reader (e.g. "Enter PIN" / "Enter CAN" / "Enter PUK"). Falls back to the
	 * generic prompt when none is given. Also pre-fills the input field with the
	 * matching PIN/CAN/PUK value read from the selected personalization.
	 *
	 * @param prompt the reader's prompt text, or {@code null}/blank for the default
	 */
	public void setPrompt(String prompt) {
		if (promptLabel == null || promptLabel.isDisposed()) {
			return;
		}
		promptLabel.setText(prompt == null || prompt.isBlank() ? DEFAULT_PASSWORD_PROMPT : prompt);
		promptLabel.getParent().layout(true, true);
		prefill(prompt);
	}

	/**
	 * Confirms the password currently entered in the input field and forwards it to
	 * the running process so the blocked PIN/CAN/PUK request can complete. A blank
	 * value is ignored.
	 */
	private void submit() {
		if (passwordText == null || passwordText.isDisposed()) {
			return;
		}
		String value = passwordText.getText().trim();
		if (value.isEmpty()) {
			return;
		}
		// Persist the password (nodePwd/0) so it is restored on the next start.
		persist();
		wizard.submitStandardReaderPassword(value);
	}

	/**
	 * Writes the current password field content to the preferences as
	 * {@code nodePwd/0}, creating the {@code de.persosim.driver.connector.ui.prefs}
	 * file on first write. Triggered on every keyboard input in the field.
	 */
	private void persist() {
		if (passwordText == null || passwordText.isDisposed()) {
			return;
		}
		PasswordModelProvider.getInstance().saveAutoPassword(passwordText.getText().trim());
	}

	/**
	 * Pre-fills the input field with the PIN/CAN/PUK value of the selected
	 * personalization that matches the requested prompt. Only applies when
	 * "Automatic Input" is checked. No-op when no profile is selected, the prompt
	 * type cannot be determined, the value is unavailable, or a Change PIN process
	 * is in progress (the user is dealing with a new PIN, so the stored value must
	 * never be filled in).
	 *
	 * @param prompt the reader's prompt text, e.g. "Enter PIN" / "Enter CAN" /
	 *               "Enter PUK"
	 */
	private void prefill(String prompt) {
		// Reset any pending automatic answer. It is re-armed below only when
		// applicable.
		wizard.getReaderPart().setAutomaticPassword(null);
		Personalization perso = wizard.getSelectedPerso();
		if (passwordText == null || passwordText.isDisposed() || perso == null || prompt == null) {
			return;
		}
		if (automaticInputCheckbox == null || automaticInputCheckbox.isDisposed()
				|| !automaticInputCheckbox.getSelection()) {
			return;
		}
		// Never pre-fill anything during a Change PIN process: the PIN Management CHAT
		// (current-PIN entry) is detected via the reader, the new-PIN prompts via
		// "NEW".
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
			passwordText.setText(value);
			// Automatic Input + verify: provide the value so getPin() returns it directly,
			// without the user pressing OK (same behaviour for Remote IFD and Virtual
			// PCSC).
			wizard.getReaderPart().setAutomaticPassword(value);
		}
	}
}
