package de.persosim.rcp.wizard;

import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.rcp.utils.PreferencesHelper;
import de.persosim.simulator.checkers.FieldCheckResult;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.PasswordChecker;
import de.persosim.simulator.checkers.PasswordChecker.PasswordType;
import de.persosim.simulator.checkers.ValueChecker;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.preferences.PasswordHistory;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.protocols.Tr03110;

/**
 * Panel on the Simulation page for entering the password (PIN / CAN / PUK) required by the Standard
 * Reader, with an "Automatic Input" option. The panel is only active for the Standard Reader. It
 * persists the entered value in the preferences and can pre-fill the value from the selected
 * personalization.
 * <p>
 * "Automatic Input" may be switched at any time, a running simulation included, and takes effect at once
 * (see {@link #onAutomaticInputToggled()}): switched on it answers a request that is already waiting and
 * arms the answer for the ones to come, switched off the next request waits for the user again. Which
 * password is asked for stays the scenario's decision throughout (see {@link #setPrompt(String)}), and the
 * OK button follows the checkbox: when it is checked, there is nothing to press it for.
 * <p>
 * Created and positioned by {@code Simulation} (top of the left side).
 */
public class AutoPasswordPanel extends Composite {

	private static final String RIGHT_PANEL = "rightPanel";

	private static final String DEFAULT_PASSWORD_PROMPT = "Enter Password:";

	/** Number of yellow flashes shown when the reader asks for a password. */
	private static final int ATTENTION_FLASHES = 3;
	/** Duration of one flash phase (yellow or default) in milliseconds. */
	private static final int ATTENTION_FLASH_INTERVAL = 250;

	/** Gap between the input field and its validation message, as in the other panels. */
	private static final int MESSAGE_SPACING = 3;

	/** Password types offered by the small type selector, in the order of the drop-down. */
	private static final PasswordType[] SELECTABLE_TYPES = { PasswordType.PIN, PasswordType.CAN, PasswordType.PUK };

	/** Tooltip of the type selector while the type is the user's choice. */
	private static final String TYPE_TOOLTIP = "Password type the entered value belongs to (PIN, CAN or PUK).";

	private final ProcessWizard wizard;

	/** Holds all controls: the frame titled "Reader Input", built like the one of the Credential Status. */
	private Group content;
	private Label promptLabel;
	private Text passwordText;
	private Button okButton;
	private Button automaticInputCheckbox;
	/** Selects which password is entered. Follows the reader's prompt while one is pending. */
	private Combo typeCombo;
	/** The reader's last prompt, so a type switch can re-evaluate the automatic answer for it. */
	private String lastPrompt;
	/**
	 * The password the running simulation asks for, {@link PasswordType#UNKNOWN} while it asks for
	 * none. As long as it is known the scenario decides the type, so the selector shows it and cannot
	 * be changed.
	 */
	private PasswordType requestedType = PasswordType.UNKNOWN;
	/** Drop-down offering the last entered passwords of the requested type. */
	private PasswordHistoryPicker historyPicker;
	/** Validation message shown below the input row, hidden while the value is fine. */
	private Label passwordWarning;
	/** The CHAT of the running authentication, shown below the "Automatic Input" checkbox. */
	private Label chatLabel;

	/** Checks the entered value: digits only, length according to the selected type. */
	private final ValueChecker passwordChecker = new PasswordChecker(this::selectedType);
	/** State of the last check, so the field colour can combine it with the attention highlight. */
	private State passwordState = State.OK;

	/** {@code true} while the reader waits for a password, i.e. the field stays highlighted. */
	private boolean attentionRequested;
	/** Remaining flash phases of the running blink sequence; 0 when it is not blinking. */
	private int remainingFlashPhases;

	/**
	 * @param parent the parent composite
	 * @param style  the SWT style (e.g. {@link SWT#BORDER})
	 * @param wizard the enclosing wizard, used to submit the password and access the reader/profile
	 */
	public AutoPasswordPanel(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		// The same frame as the Credential Status below it: a Group filling this panel (which itself
		// has no margins), with the same inner margins. The Group gets the panel surface and the bold
		// section title from the stylesheet's element rules ("Group"), so the CSS class set on it is
		// only a marker for restyling this one frame later.
		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		content = new Group(this, SWT.NONE);
		content.setText("Reader Input");
		content.setToolTipText("Answers the password requests of the Standard Reader (PIN / CAN / PUK)");
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "readerInputTitle");
		content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		layout.verticalSpacing = 10;
		content.setLayout(layout);

		promptLabel = new Label(content, SWT.NONE);
		// Same blue as the field captions of the other panels (e.g. Credential Status).
		promptLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		promptLabel.setText(DEFAULT_PASSWORD_PROMPT);
		promptLabel.setToolTipText("Enter the appropriate password (PIN, PUK, or CAN) for automatic input.");

		// Input row and its validation message form one block, so the message sits as close below the
		// field as in the other panels (verticalSpacing 3) while the block keeps the panel's spacing to
		// the prompt above and the "Automatic Input" row below.
		Composite inputBlock = new Composite(content, SWT.NONE);
		inputBlock.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		inputBlock.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout inputBlockLayout = new GridLayout(1, false);
		inputBlockLayout.marginWidth = 0;
		inputBlockLayout.marginHeight = 0;
		inputBlockLayout.verticalSpacing = MESSAGE_SPACING;
		inputBlock.setLayout(inputBlockLayout);

		// Row holding the password input field and an OK button to confirm and
		// submit the entered value to the running process.
		Composite inputRow = new Composite(inputBlock, SWT.NONE);
		// Same CSS class as the panel itself, so the row does not show up as a lighter block.
		inputRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		inputRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		GridLayout inputLayout = new GridLayout(4, false);
		inputLayout.marginWidth = 0;
		inputLayout.marginHeight = 0;
		// 6, not 10: at the fixed width of the left area the field then shows a ten-digit PUK
		// without scrolling (on GTK the row needs 282 px of the 286 px the frame offers).
		inputLayout.horizontalSpacing = 6;
		inputRow.setLayout(inputLayout);

		// Which password is being entered. While the reader asks for one this follows its prompt.
		// Beforehand it is the user's choice, so an entered value can be stored for the right type.
		typeCombo = new Combo(inputRow, SWT.READ_ONLY);
		for (PasswordType type : SELECTABLE_TYPES) {
			typeCombo.add(type.name());
		}
		typeCombo.select(0);
		// The selector takes its natural width without a hint: just the widest entry
		// ("PIN"/"CAN"/"PUK") plus the drop-down arrow. A hint computed here would use the pre-CSS font.
		typeCombo.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
		typeCombo.setToolTipText(TYPE_TOOLTIP);
		// Switching the type shows the value belonging to it (fires on user interaction only, not on
		// the programmatic select() that follows the reader's prompt).
		typeCombo.addListener(SWT.Selection, e -> {
			showStoredValue(selectedType());
			refreshHistory();
			// Re-arm the automatic answer with the value now shown, so switching the type during a
			// request also changes what is submitted automatically.
			prefill(lastPrompt);
			validatePassword();
		});

		passwordText = new Text(inputRow, SWT.BORDER);
		passwordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		passwordText.setToolTipText("Context-related password value (PIN, PUK, or CAN).");
		// The value is saved by the OK button (see submit), not while typing.
		// Allow confirming with the Enter key as well as the OK button.
		passwordText.addSelectionListener(SelectionListener.widgetDefaultSelectedAdapter(e -> submit()));

		// Drop-down with the last entered passwords of the requested type, right at the field.
		historyPicker = new PasswordHistoryPicker(inputRow);
		historyPicker.setLayoutData(new GridData(SWT.LEFT, SWT.FILL, false, false));
		historyPicker.setSelectionListener(this::applyHistoryValue);

		okButton = new Button(inputRow, SWT.PUSH);
		okButton.setText("OK");
		GridData okData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
		// Slightly narrower than before, so the input field left of it gains the space.
		okData.widthHint = 46;
		okButton.setLayoutData(okData);
		okButton.setToolTipText(
				"Save the entered password and, while the simulation waits for it, submit it as well.");
		okButton.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> submit()));

		// Validation message below the input row. Its line is reserved permanently (no exclude), so the
		// panel is one line taller and the "Automatic Input" row below stays fully readable when a
		// message appears and is not pushed out of the area.
		passwordWarning = ValidatedInput.createFinding(inputBlock,
				new GridData(SWT.FILL, SWT.TOP, true, false), true);
		passwordWarning.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		// Validate on every change, also on the programmatic pre-fill.
		passwordText.addListener(SWT.Modify, e -> validatePassword());

		automaticInputCheckbox = new Button(content, SWT.CHECK);
		automaticInputCheckbox.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		automaticInputCheckbox.setText("Automatic Input   "); // SWT-CHECK-Button-Clipping-Bug: do not remove trailing
																// spaces!
		automaticInputCheckbox.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		automaticInputCheckbox
				.setToolTipText("Enable automatic input of the appropriate password (PIN, PUK, or CAN).");
		// May be switched during a running simulation and takes effect immediately (see
		// onAutomaticInputToggled).
		automaticInputCheckbox
				.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> onAutomaticInputToggled()));

		// The CHAT of the running authentication, below the checkbox: the same text the reader shows
		// ("Terminal type: AT" / "Requested access rights: 000513FF00", a line each). Its height is
		// reserved permanently for both lines (no exclude either), so nothing below it moves when a CHAT
		// arrives or is dropped.
		chatLabel = new Label(content, SWT.NONE);
		chatLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData chatData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		chatData.heightHint = 2 * chatLabel.computeSize(SWT.DEFAULT, SWT.DEFAULT).y;
		chatLabel.setLayoutData(chatData);

		updateStatus();
		initialisePassword();
	}

	/**
	 * Shows the CHAT of the running authentication below the "Automatic Input" checkbox: the line the
	 * reader displays, e.g. {@code Terminaltype: AT Requested accessrights: 000513FF00}. Only the
	 * Standard Reader uses this panel, so nothing is shown for any other reader type.
	 *
	 * @param text    the line, {@code null} or empty to leave it blank
	 * @param tooltip what the line explains on hover, or {@code null}
	 */
	public void setChat(String text, String tooltip) {
		if (chatLabel == null || chatLabel.isDisposed()) {
			return;
		}
		boolean shown = isStandardReader() && text != null && !text.isBlank();
		chatLabel.setText(shown ? text : "");
		chatLabel.setToolTipText(shown ? tooltip : null);
		// The text may be longer than the panel, so the line is laid out again for its own width.
		chatLabel.getParent().layout(true, true);
	}

	/**
	 * Empties the password field (and drops a pending automatic answer). Used when no profile is
	 * selected, since there is then nothing to authenticate against. The value persisted in the preferences
	 * is left alone, so it comes back with the next profile.
	 */
	public void clearPassword() {
		clearAttention();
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
		if (isStandardReader()) {
			// Activate Panel
			setEnabled(true);
			passwordText.setEnabled(true);
			automaticInputCheckbox.setEnabled(true);
			automaticInputCheckbox.setGrayed(false);
			if (wizard.getSelectedPerso() == null) {
				// Without a profile the field has to stay empty.
				clearPassword();
			} else {
				// The panel is built before a profile is selected, so the initial value may only become
				// available now. Fills the field only while it is still empty.
				initialisePassword();
			}

			setLabelsEnabled(content, true);
		} else {
			// Deactivate Panel and all Components
			setEnabled(false);
			// This panel requests no password now, so drop any highlighting.
			clearAttention();
			passwordText.setEnabled(false);
			automaticInputCheckbox.setEnabled(false);
			automaticInputCheckbox.setGrayed(true);
			automaticInputCheckbox.setSelection(false);
			passwordText.setText("");
			// No CHAT is displayed for a reader whose password entry this panel does not serve.
			setChat(null, null);

			// Optional: Grey label
			setLabelsEnabled(content, false);
		}
		updateTypeSelectorEnablement();
		updateOkButtonEnablement();
		refreshHistory();
		// Enabled or disabled is a state the stylesheet distinguishes (dimmed text), so the panel is styled
		// again once the enablement is settled.
		ThemeApplier.apply(this);
	}

	/**
	 * "OK" saves the entered password and, while the workflow waits for one, submits it. Its enablement
	 * follows the "Automatic Input" checkbox: checked, the value is answered without the user and OK is
	 * disabled. Unchecked, it is enabled, also before the workflow asks for anything, since OK saves as
	 * well. A reader type without password entry has no entry at all, hence no enabled OK either.
	 */
	private void updateOkButtonEnablement() {
		if (okButton == null || okButton.isDisposed()) {
			return;
		}
		okButton.setEnabled(isEntryAllowed());
		// The disabled fill is a rule of its own in the stylesheet, so the button is styled again here.
		ThemeApplier.apply(okButton);
	}

	/**
	 * Fills the empty field with a PIN to start from: the most recently entered one if the PIN history
	 * holds any, otherwise the PIN of the selected profile. An entry already in the field (typed or
	 * picked) is never overwritten.
	 */
	private void initialisePassword() {
		if (passwordText == null || passwordText.isDisposed() || !passwordText.getText().trim().isEmpty()) {
			return;
		}
		if (wizard.getSelectedPerso() == null) {
			// Without a selected profile the panel stays empty, as everywhere else on this page.
			return;
		}
		// A running request decides the type. Only without one the panel starts at the PIN.
		PasswordType type = requestedType == PasswordType.UNKNOWN ? PasswordType.PIN : requestedType;
		selectType(type);
		showStoredValue(type);
		refreshHistory();
	}

	/**
	 * Shows the value belonging to the given type: the most recently entered one of its history, or
	 * else the value read from the selected profile. Leaves the field as it is when neither exists, so
	 * nothing is silently cleared.
	 *
	 * @param type the password type to show a value for
	 */
	private void showStoredValue(PasswordType type) {
		if (passwordText == null || passwordText.isDisposed()) {
			return;
		}
		List<String> stored = PasswordHistory.get(type);
		String value = stored.isEmpty() ? profilePassword(type) : stored.get(0);
		if (value == null || value.isBlank()) {
			return;
		}
		passwordText.setText(value);
		passwordText.setSelection(passwordText.getCharCount());
	}

	/**
	 * @param type the password type
	 * @return that password of the selected profile, or {@code null} without a profile or for an
	 *         unknown type
	 */
	private String profilePassword(PasswordType type) {
		Personalization perso = wizard.getSelectedPerso();
		if (perso == null) {
			return null;
		}
		Byte passwordId = switch (type) {
		case PIN -> Tr03110.ID_PIN;
		case CAN -> Tr03110.ID_CAN;
		case PUK -> Tr03110.ID_PUK;
		default -> null;
		};
		return passwordId == null ? null : PersonalizationHelper.getPasswordFromMasterFile(perso, passwordId);
	}

	/** @return the password type currently selected in the type selector */
	private PasswordType selectedType() {
		if (typeCombo == null || typeCombo.isDisposed()) {
			return PasswordType.UNKNOWN;
		}
		int index = typeCombo.getSelectionIndex();
		return index < 0 ? PasswordType.UNKNOWN : SELECTABLE_TYPES[index];
	}

	/**
	 * Selects the given type in the selector, so the checker, the history and the offered list follow
	 * the password the reader asks for. An unknown type leaves the user's choice untouched.
	 *
	 * @param type the type the reader asked for
	 */
	private void selectType(PasswordType type) {
		if (typeCombo == null || typeCombo.isDisposed() || type == null || type == PasswordType.UNKNOWN) {
			return;
		}
		for (int i = 0; i < SELECTABLE_TYPES.length; i++) {
			if (SELECTABLE_TYPES[i] == type) {
				typeCombo.select(i);
				return;
			}
		}
	}

	/**
	 * The selector is the user's choice only while nothing is being asked for. As soon as the running
	 * simulation asks for a concrete password the scenario decides the type. The selector then shows
	 * it and is read-only, so the value cannot be entered against the wrong password.
	 *
	 * @param standardReader whether the Standard Reader is selected, i.e. this panel is used at all
	 * @param requestedType  the password the simulation asks for, {@link PasswordType#UNKNOWN} if none
	 * @return whether the type selector may be operated
	 */
	static boolean typeSelectorEnabled(boolean standardReader, PasswordType requestedType) {
		return standardReader && requestedType == PasswordType.UNKNOWN;
	}

	/** Applies {@link #typeSelectorEnabled} to the selector, with a tooltip saying why it is locked. */
	private void updateTypeSelectorEnablement() {
		if (typeCombo == null || typeCombo.isDisposed()) {
			return;
		}
		boolean enabled = typeSelectorEnabled(isStandardReader(), requestedType);
		typeCombo.setEnabled(enabled);
		typeCombo.setToolTipText(enabled ? TYPE_TOOLTIP
				: "The simulation asks for the " + requestedType.name()
						+ ", so the type cannot be changed while that request is open.");
		// Disabled is a state of its own in the stylesheet (dimmed text), so the selector is styled again.
		ThemeApplier.apply(typeCombo);
	}

	/** Puts a picked value into the field, so it can be confirmed (or edited) as if it was typed. */
	private void applyHistoryValue(String value) {
		if (passwordText == null || passwordText.isDisposed() || value == null) {
			return;
		}
		passwordText.setText(value);
		passwordText.setSelection(passwordText.getCharCount());
		passwordText.setFocus();
	}

	/**
	 * Reloads the offered passwords for the currently requested type. The drop-down is only usable for
	 * the Standard Reader and only while something is stored.
	 */
	private void refreshHistory() {
		if (historyPicker == null || historyPicker.isDisposed()) {
			return;
		}
		boolean standardReader = isStandardReader();
		historyPicker.setItems(standardReader ? PasswordHistory.get(selectedType()) : List.of());
		historyPicker.setEnabled(standardReader);
	}

	/**
	 * @return whether the user may enter and save a password at all: the Standard Reader is selected and
	 *         "Automatic Input" is unchecked, i.e. the value is not answered without the user.
	 *         Independent of a running request, because OK also saves a password before the workflow
	 *         asks for one.
	 */
	private boolean isEntryAllowed() {
		return entryAllowed(isStandardReader(), isAutomaticInput());
	}

	/**
	 * The rule behind the OK button, as a decision: entry belongs to the Standard Reader, and with
	 * "Automatic Input" checked the value is answered without the user, so there is nothing to press OK
	 * for. Independent of a running request, because OK saves a password before the workflow asks for one
	 * as well.
	 *
	 * @param standardReader whether the Standard Reader is selected
	 * @param automaticInput whether "Automatic Input" is checked
	 * @return whether the user may enter and submit a password
	 */
	static boolean entryAllowed(boolean standardReader, boolean automaticInput) {
		return standardReader && !automaticInput;
	}

	/** @return whether "Automatic Input" is checked, i.e. a request is answered without the user */
	private boolean isAutomaticInput() {
		return automaticInputCheckbox != null && !automaticInputCheckbox.isDisposed()
				&& automaticInputCheckbox.getSelection();
	}

	/** @return whether the Standard Reader is selected, i.e. this panel's password is used at all */
	private static boolean isStandardReader() {
		return PreferenceConstants.ReaderType.STANDARD.equals(PreferencesHelper.getReaderType());
	}

	/**
	 * Enables or disables every label below the given composite, including the ones nested in the
	 * input block (prompt and validation message).
	 *
	 * @param parent  the composite to walk
	 * @param enabled whether the labels are enabled
	 */
	private static void setLabelsEnabled(Composite parent, boolean enabled) {
		for (Control child : parent.getChildren()) {
			if (child instanceof Label label) {
				label.setEnabled(enabled);
			} else if (child instanceof Composite composite) {
				setLabelsEnabled(composite, enabled);
			}
		}
	}

	/**
	 * Highlights the input field because the reader waits for a password (PIN/CAN/PUK) to be entered
	 * and confirmed with OK: the field flashes yellow {@value #ATTENTION_FLASHES} times and then stays
	 * yellow until {@link #clearAttention()}.
	 */
	public void requestAttention() {
		if (passwordText == null || passwordText.isDisposed()) {
			return;
		}
		attentionRequested = true;
		// The prompt has already named the type (setPrompt runs first), so the selector is locked now.
		updateTypeSelectorEnablement();
		updateOkButtonEnablement();
		// Two phases per flash (highlighted, plain). The sequence ends highlighted, see flashStep.
		remainingFlashPhases = ATTENTION_FLASHES * 2;
		flashStep();
	}

	/**
	 * Restores the input field's regular colour once the password was entered/confirmed or nothing is
	 * requested.
	 */
	public void clearAttention() {
		attentionRequested = false;
		remainingFlashPhases = 0;
		// The request is over, so the type is the user's choice again.
		requestedType = PasswordType.UNKNOWN;
		updateTypeSelectorEnablement();
		applyFieldColour();
		updateOkButtonEnablement();
	}

	/** @return {@code true} while the field is highlighted because a password is awaited */
	public boolean isAttentionRequested() {
		return attentionRequested;
	}

	/** One phase of the blink sequence. The last phase leaves the field in its resting colour. */
	private void flashStep() {
		if (passwordText == null || passwordText.isDisposed() || !attentionRequested) {
			return;
		}
		if (remainingFlashPhases > 0) {
			boolean highlighted = remainingFlashPhases % 2 == 0;
			if (highlighted) {
				ValidatedInput.applyStateColours(passwordText, State.WARNING);
			} else {
				ValidatedInput.applyFieldColours(passwordText, true);
			}
			remainingFlashPhases--;
			passwordText.getDisplay().timerExec(ATTENTION_FLASH_INTERVAL, this::flashStep);
			return;
		}
		// Sequence finished: the field stays highlighted (or red if the entry is invalid).
		applyFieldColour();
	}

	/**
	 * Checks the entered value against the requested password and shows the result: a non-digit is an
	 * error (red), a wrong length a warning (yellow), and the reason appears below the input row.
	 *
	 * @return the check result
	 */
	private FieldCheckResult validatePassword() {
		if (passwordText == null || passwordText.isDisposed()) {
			return FieldCheckResult.OK;
		}
		// Only the Standard Reader takes a PIN/CAN/PUK from this panel. For a Basic Reader (or any other
		// type) there is nothing to check, so neither a message nor a colour must appear.
		FieldCheckResult result = isStandardReader() ? passwordChecker.check(passwordText.getText().trim())
				: FieldCheckResult.OK;
		passwordState = result.getState();

		if (passwordWarning != null && !passwordWarning.isDisposed()) {
			ValidatedInput.showFinding(passwordWarning, result.getReason(), result.getState());
			passwordWarning.getParent().layout(true, true);
			// Let the panel (and with it the surrounding page) grow should the message wrap.
			requestLayout();
		}
		applyFieldColour();
		return result;
	}

	/**
	 * Colours the input field: an invalid entry wins (red for a non-digit, yellow for a wrong length),
	 * otherwise the field stays yellow while a password is awaited and plain when it is not.
	 */
	private void applyFieldColour() {
		if (passwordText == null || passwordText.isDisposed()) {
			return;
		}
		if (passwordState == State.ERROR) {
			ValidatedInput.applyStateColours(passwordText, State.ERROR);
		} else if (passwordState == State.WARNING || attentionRequested) {
			ValidatedInput.applyStateColours(passwordText, State.WARNING);
		} else {
			// The same look as every other input field. The inherited panel surface would make the
			// field disappear into the page.
			ValidatedInput.applyFieldColours(passwordText, true);
		}
	}

	/**
	 * @param prompt the reader's prompt
	 * @return whether it asks for a *new* password (Change PIN), which no stored value can answer
	 */
	private static boolean asksForNewPassword(String prompt) {
		return prompt != null && prompt.toUpperCase().contains("NEW");
	}

	/**
	 * @param prompt the reader's prompt, e.g. "Enter PIN"
	 * @return the password the prompt asks for, {@link PasswordType#UNKNOWN} if it names none
	 */
	static PasswordType passwordTypeOf(String prompt) {
		if (prompt == null) {
			return PasswordType.UNKNOWN;
		}
		String upper = prompt.toUpperCase();
		if (upper.contains("PUK")) {
			return PasswordType.PUK;
		}
		if (upper.contains("CAN")) {
			return PasswordType.CAN;
		}
		if (upper.contains("PIN")) {
			return PasswordType.PIN;
		}
		return PasswordType.UNKNOWN;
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
		lastPrompt = prompt;
		promptLabel.setText(prompt == null || prompt.isBlank() ? DEFAULT_PASSWORD_PROMPT : prompt);
		promptLabel.getParent().layout(true, true);
		// A prompt naming a password is the scenario deciding the type: it is preselected and locked.
		// A prompt naming none (the reader shows something else) hands the choice back to the user.
		requestedType = passwordTypeOf(prompt);
		selectType(requestedType);
		updateTypeSelectorEnablement();
		// Whichever type the request switched to, the field shows that type's current value, which OK then
		// submits and the automatic answer below uses. A prompt asking for a *new* password is left alone;
		// there is nothing stored to answer it with.
		if (!asksForNewPassword(prompt)) {
			showStoredValue(selectedType());
		}
		refreshHistory();
		prefill(prompt);
		validatePassword();
	}

	/**
	 * Confirms the password currently entered in the input field and forwards it to
	 * the running process so the blocked PIN/CAN/PUK request can complete. A blank
	 * value is ignored.
	 */
	private void submit() {
		if (passwordText == null || passwordText.isDisposed() || !isEntryAllowed()) {
			return;
		}
		String value = passwordText.getText().trim();
		if (value.isEmpty()) {
			return;
		}
		// Saving is what OK does in the first place. The password history is the single place PIN/CAN/PUK
		// are stored in the preferences, so the value is restored from there on the next start as well.
		PasswordHistory.remember(selectedType(), value);
		refreshHistory();

		// Only a running request can be answered. Before the workflow asks for anything, OK just saves.
		if (attentionRequested) {
			// The request is answered: back to the default colours here and in the flow bar.
			clearAttention();
			wizard.submitStandardReaderPassword(value);
		}
	}

	/**
	 * Arms the automatic answer for the requests to come: the reader returns it from {@code getPin()}
	 * directly, without the user pressing OK (same behaviour for Remote IFD and Virtual PCSC). Any
	 * armed value is dropped first, so this also disarms it.
	 *
	 * @param prompt the reader's prompt text, e.g. "Enter PIN" / "Enter CAN" / "Enter PUK"
	 */
	private void prefill(String prompt) {
		// Reset any pending automatic answer. It is re-armed below only when applicable.
		wizard.getReaderPart().setAutomaticPassword(null);
		String value = automaticAnswer(prompt);
		if (value != null) {
			wizard.getReaderPart().setAutomaticPassword(value);
		}
	}

	/**
	 * The answer "Automatic Input" gives to the given prompt. This is the one place that decides it, used
	 * both for arming the answer of the next request and for answering one that is already waiting.
	 * <p>
	 * Nothing is answered without "Automatic Input", without a profile, for a prompt whose type cannot be
	 * determined, or during a Change PIN process resp. for a prompt asking for a *new* password: the user
	 * is dealing with a new PIN there, and a stored value must never be submitted for it (the PIN
	 * Management CHAT is recognised through the reader, the new-PIN prompts through "NEW").
	 *
	 * @param prompt the reader's prompt text
	 * @return the value to submit, or {@code null} where nothing may be answered automatically
	 */
	private String automaticAnswer(String prompt) {
		Personalization perso = wizard.getSelectedPerso();
		if (passwordText == null || passwordText.isDisposed() || perso == null) {
			return null;
		}
		if (!answersAutomatically(isAutomaticInput(), wizard.isPinManagementRequested(), prompt)) {
			return null;
		}
		// Exactly the value shown in the field (put there for the requested type by setPrompt or picked
		// by the user), so the automatic answer and OK always submit the same thing.
		String value = passwordText.getText().trim();
		return value.isEmpty() ? null : value;
	}

	/**
	 * Whether "Automatic Input" answers the given prompt at all, as a decision of its own: only when it is
	 * switched on, only for a prompt naming one of the three passwords, and never for a new password:
	 * during a Change PIN process the user is dealing with a PIN that is not stored anywhere, so nothing
	 * may be submitted for it.
	 *
	 * @param automaticInput          whether "Automatic Input" is checked
	 * @param pinManagementRequested  whether a Change PIN process is running
	 * @param prompt                  the reader's prompt text
	 * @return whether an answer is given without the user
	 */
	static boolean answersAutomatically(boolean automaticInput, boolean pinManagementRequested, String prompt) {
		if (!automaticInput || pinManagementRequested || prompt == null) {
			return false;
		}
		return !asksForNewPassword(prompt) && passwordTypeOf(prompt) != PasswordType.UNKNOWN;
	}

	/**
	 * Switched during a running simulation (the purpose of the checkbox), the new setting has to
	 * take effect at once:
	 * <ul>
	 * <li>switched on: the answer is armed for the requests to come and a request that is
	 * already waiting is answered right away. The armed value cannot reach that one (the reader
	 * consumes it when a request starts), so without this the simulation would stand still with
	 * a disabled OK button.</li>
	 * <li>switched off: the armed value is dropped, so the next request waits for the user
	 * again.</li>
	 * </ul>
	 * Which password is asked for stays the scenario's decision either way (see {@link #setPrompt}), and the
	 * OK button follows the checkbox.
	 */
	private void onAutomaticInputToggled() {
		updateOkButtonEnablement();
		if (!isAutomaticInput()) {
			wizard.getReaderPart().setAutomaticPassword(null);
			return;
		}
		prefill(lastPrompt);
		answerPendingRequestAutomatically();
	}

	/**
	 * Answers a request the reader is already waiting for, the same way OK does. Used when "Automatic
	 * Input" is switched on while a password is awaited. Does nothing where the automatic input may not
	 * answer this prompt at all (a new PIN, an unknown type, no value).
	 */
	private void answerPendingRequestAutomatically() {
		if (!attentionRequested) {
			return;
		}
		String value = automaticAnswer(lastPrompt);
		if (value == null) {
			return;
		}
		clearAttention();
		wizard.submitStandardReaderPassword(value);
	}
}
