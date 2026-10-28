package de.persosim.rcp.wizard;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.checkers.AndChecker;
import de.persosim.simulator.checkers.FieldCheckResult;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.checkers.LengthChecker;
import de.persosim.simulator.checkers.MaxValueChecker;
import de.persosim.simulator.checkers.NumberChecker;
import de.persosim.simulator.checkers.PinChecker;
import de.persosim.simulator.checkers.ValueChecker;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;

/**
 * Framed, editable panel showing the PIN / CAN / PUK values and their default retry/reset counters
 * of the currently selected personalization. The frame is an SWT {@link Group} titled "Credentials"
 * (SWT forbids subclassing {@code Group}, so this stays a {@link Composite} wrapping one).
 * <p>
 * As a {@link ProfileSectionPanel} it takes part in the enclosing {@link RetrievedDataPanel}'s
 * Edit/Done flow: in edit mode all fields become editable and are validated live with a
 * {@link NumberChecker} (digit-only). On save the values are written back into the personalization:
 * passwords via {@link PersonalizationHelper#setPasswordInMasterFile}, counters via
 * {@link PersonalizationHelper#setRetryCounterInMasterFile}. For the PIN that is the tries it has left ("Retries
 * left"), its initial value staying what unblocking restores. Row labels/values use
 * the same e4 CSS classes as the {@link EIDPanel} ({@code fieldHeader} / {@code fieldValue}).
 */
public class CredentialPanel extends Composite implements ProfileSectionPanel {

	private static final String RIGHT_PANEL = "rightPanel";

	/** Placeholder shown for a password/counter that is not present in the profile. */
	private static final String NOT_SET = "";

	/** Base title of the credentials frame (a "*" is appended while any value is changed). */
	private static final String CREDENTIALS_TITLE = "Credentials";

	/** Counter column label for the PIN row (the PIN retry counter). */
	private static final String LABEL_RETRIES_LEFT = "Retries left";
	/** Counter column label for the PUK row (the PUK reset counter). */
	private static final String LABEL_RESET_COUNT = "Reset Counter";

	/**
	 * The warning for a PIN with more tries than {@link Tr03110#PIN_RETRY_COUNTER}. The card reports such a counter
	 * correctly (63C6 for 6 left, TR-03110-3 B.14), but a terminal built for the 3 tries of BSI TR-03127 only knows
	 * 9000, 63C2, 63C1 and 63C0: after the first wrong PIN it cannot read the counter, and the AusweisApp then
	 * reconnects to the card again and again. A warning, not an error: other test tools read 63CX in general.
	 */
	static final String MORE_THAN_THREE_TRIES = "More than 3 tries: terminals expecting the 3 of BSI TR-03127"
			+ " (e.g. the AusweisApp) cannot read the counter after a wrong PIN.";
	/** Marker appended to a field label / the group title while the value(s) differ from the loaded ones. */
	private static final String CHANGED_MARKER = " *";

	/** PIN length while the "T-PIN" checkbox is checked. */
	private static final int T_PIN_LENGTH = 5;
	/** Regular (non-T-PIN) PIN length. */
	private static final int PIN_DEFAULT_LENGTH = 6;

	/** Fixed width of the "T-PIN" checkbox column (and its spacer on other rows). */
	private static final int T_PIN_COLUMN_WIDTH = 60;
	/**
	 * Minimum width of the retry/reset counter column (and its spacer on CAN). The column is widened to its
	 * widest caption, see {@link #fitCounterColumn()}. On GTK "Reset Counter" needs 105 px.
	 */
	private static final int COUNTER_COLUMN_WIDTH = 100;

	/** An editable field: either a PIN/CAN/PUK password or its default retry/reset counter. */
	private static final class CredentialField {
		private final byte passwordId;
		private final String label;
		private final boolean counter; // true = default retry/reset counter, false = password value
		private final Label labelWidget;
		private final Text value;
		private final Label warning;
		private final ValueChecker checker;
		private String original = "";

		private CredentialField(byte passwordId, String label, boolean counter, Label labelWidget, Text value,
				Label warning, ValueChecker checker) {
			this.passwordId = passwordId;
			this.label = label;
			this.counter = counter;
			this.labelWidget = labelWidget;
			this.value = value;
			this.warning = warning;
			this.checker = checker;
		}
	}

	/** Personalization whose PIN/CAN/PUK data is shown/edited, or {@code null} for none. */
	private Personalization perso;
	/** The titled frame holding the credential rows. */
	private Group frame;
	/** The editable fields (PIN/CAN/PUK values and PIN/PUK default counters). */
	private final List<CredentialField> fields = new ArrayList<>();
	/** The PIN/CAN/PUK row composites, kept so their heights can be equalized for uniform row spacing. */
	private final List<Composite> credentialRows = new ArrayList<>();
	/** Guards re-entrancy while equalizing row heights (setting heightHint + layout re-fires Resize). */
	private boolean equalizingRows;
	/** The cells of the counter column (both counter fields and the CAN row's spacer), sized together. */
	private final List<Composite> counterCells = new ArrayList<>();
	/** The captions of the counter column ("Retries left", "Reset Counter"), whose widest decides its width. */
	private final List<Label> counterCaptions = new ArrayList<>();
	/** "T-PIN" checkbox (PIN row only): when checked, the PIN must have 5 digits, otherwise 6. */
	private Button tPinCheckbox;
	/** The PIN value field, whose length constraint depends on {@link #tPinCheckbox}. */
	private CredentialField pinField;

	private boolean editing;
	/** Set while values are updated programmatically to suppress the change listener. */
	private boolean updating;
	/** {@code true} once at least one value differs from the loaded one. */
	private boolean dirty;
	/** Notified when the dirty state may have changed / layout needs a refresh (set by the container). */
	private Runnable changeListener;

	/**
	 * @param parent the parent composite
	 * @param style  the SWT style (e.g. {@link SWT#BORDER})
	 */
	public CredentialPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText(CREDENTIALS_TITLE);
		frame.setToolTipText("PIN / CAN / PUK values and their retry counters of the selected profile");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "credentialsTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 2; // minimal, uniform gap between the PIN/CAN/PUK rows
		frame.setLayout(frameLayout);

		// Build the three rows once. Values are (re)filled by update(). Value fields must be digits of an
		// exact length (PIN/CAN 6, PUK 10, wrong length = error). Counter fields are digit-only.
		createCredentialRow(Tr03110.ID_PIN, "PIN", PIN_DEFAULT_LENGTH, LABEL_RETRIES_LEFT);
		createCredentialRow(Tr03110.ID_CAN, "CAN", 6, null); // CAN has no reset counter
		createCredentialRow(Tr03110.ID_PUK, "PUK", 10, LABEL_RESET_COUNT);

		// Keep the three rows at the same height so the vertical spacing between PIN/CAN/PUK is uniform
		// (the PIN row is otherwise taller because of its "T-PIN" column).
		frame.addListener(SWT.Resize, e -> equalizeRowHeights());
		// The stylesheet sets the captions' font after the widgets were built, and that changes no size, so no
		// Resize follows. The first paint comes after it: the column is fitted there (a no-op once it fits).
		frame.addListener(SWT.Paint, e -> {
			if (!equalizingRows && fitCounterColumn()) {
				frame.layout(true, true);
			}
		});

		update(null);
		setEditing(false);
	}

	/**
	 * Registers a callback invoked whenever the dirty state may have changed or the content height
	 * changed, so the enclosing {@link RetrievedDataPanel} can refresh its header and scrollbar.
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	@Override
	public void update(Personalization perso) {
		this.perso = perso;
		updating = true;
		try {
			for (CredentialField field : fields) {
				String text;
				if (perso == null) {
					text = NOT_SET;
				} else if (field.counter) {
					Integer counter = PersonalizationHelper.getRetryCounterFromMasterFile(perso, field.passwordId);
					text = counter == null ? NOT_SET : Integer.toString(counter);
				} else {
					String value = PersonalizationHelper.getPasswordFromMasterFile(perso, field.passwordId);
					text = value == null ? NOT_SET : value;
				}
				field.value.setText(text);
				field.value.setToolTipText(text);
				field.original = text;
			}
			// Reflect the loaded PIN length: a 5-digit PIN is a T-PIN (indicator checked), else 6.
			updateTPinFromPin();
		} finally {
			updating = false;
		}
		// Every field is checked, the loaded values included (a 5-digit PIN without T-PIN, for instance).
		// Without a profile the fields show a placeholder, which there is nothing to judge about.
		if (perso == null) {
			clearWarnings();
		} else {
			validateAllFields();
		}
		updateChangeMarkers();
		// The stylesheet has set the captions' font by now, so the counter column can be fitted to it.
		equalizeRowHeights();
		frame.layout(true, true);
		layout(true, true);
	}

	/** Checks every field and shows the verdict, including for the loaded values. */
	private void validateAllFields() {
		for (CredentialField field : fields) {
			validateField(field);
		}
	}

	/** Drops the validation feedback of every field. Used when there is no profile to judge. */
	private void clearWarnings() {
		for (CredentialField field : fields) {
			clearWarning(field);
		}
	}

	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		for (CredentialField field : fields) {
			field.value.setEditable(editing);
			ValidatedInput.applyFieldColours(field.value, editing);
			// Without a profile there is nothing to judge yet. With one, every field is checked.
			if (perso == null) {
				clearWarning(field);
			} else {
				validateField(field);
			}
		}
		// The "T-PIN" checkbox is editable only in edit mode. Its loaded state is set by update().
		if (tPinCheckbox != null && !tPinCheckbox.isDisposed()) {
			tPinCheckbox.setEnabled(editing);
		}
		equalizeRowHeights();
		frame.layout(true, true);
		layout(true, true);
	}

	@Override
	public boolean isDirty() {
		return dirty;
	}

	@Override
	public boolean validate() {
		boolean allValid = true;
		for (CredentialField field : fields) {
			if (validateField(field).getState() != FieldCheckResult.State.OK) {
				allValid = false;
			}
		}
		equalizeRowHeights();
		frame.layout(true, true);
		layout(true, true);
		return allValid;
	}

	@Override
	public void revertChanges() {
		updating = true;
		try {
			for (CredentialField field : fields) {
				field.value.setText(field.original);
			}
		} finally {
			updating = false;
		}
		// Discard a manual "T-PIN" toggle: reset the checkbox to the restored PIN length.
		updateTPinFromPin();
		// The fields hold the loaded values again: judge those and drop the verdict of the discarded edit.
		validateAllFields();
		updateChangeMarkers();
		frame.layout(true, true);
		layout(true, true);
	}

	@Override
	public void revertInvalidFields() {
		updating = true;
		try {
			for (CredentialField field : fields) {
				if (field.checker != null
						&& field.checker.check(field.value.getText()).getState() == FieldCheckResult.State.ERROR) {
					field.value.setText(field.original);
					// Judge the restored (loaded) value and drop the verdict of the discarded entry.
					validateField(field);
				}
			}
		} finally {
			updating = false;
		}
	}

	@Override
	public List<String> applyChangesToPerso() {
		List<String> skipped = new ArrayList<>();
		if (perso == null) {
			return skipped;
		}
		for (CredentialField field : fields) {
			String current = field.value.getText();
			if (current.equals(field.original)) {
				continue; // unchanged
			}
			if (!writeBack(field, current)) {
				skipped.add(field.label.replace(":", ""));
			}
		}
		return skipped;
	}

	/** Writes one changed field back into the personalization. Returns {@code false} if it was skipped. */
	private boolean writeBack(CredentialField field, String current) {
		try {
			if (field.counter) {
				return PersonalizationHelper.setRetryCounterInMasterFile(perso, field.passwordId,
						Integer.parseInt(current.trim()));
			}
			if (Tr03110.ID_PIN == field.passwordId) {
				// Accept both the 5-digit T-PIN and the 6-digit PIN when saving.
				PersonalizationHelper.setPasswordLengthInMasterFile(perso, field.passwordId, T_PIN_LENGTH,
						PIN_DEFAULT_LENGTH);
			}
			return PersonalizationHelper.setPasswordInMasterFile(perso, field.passwordId,
					current.getBytes(StandardCharsets.UTF_8));
		} catch (AccessDeniedException | RuntimeException e) {
			BasicLogger.logException(getClass(), e, LogLevel.WARN);
			return false;
		}
	}

	@Override
	public void rebaseline() {
		for (CredentialField field : fields) {
			field.original = field.value.getText();
		}
		updateChangeMarkers();
	}

	/** Reacts to a value edit: recomputes the dirty state, revalidates while editing, and notifies. */
	private void onValueEdit(CredentialField field) {
		if (updating) {
			return;
		}
		updateChangeMarkers();
		if (editing) {
			validateField(field);
			equalizeRowHeights();
			frame.layout(true, true);
			layout(true, true);
		}
		notifyChange();
	}

	/**
	 * Recomputes the dirty state and reflects it, analogous to the {@link EIDPanel}: each field whose
	 * value differs from the loaded one gets a "*" appended to its label, and the "Credentials" group
	 * title gets a "*" while any field is changed.
	 */
	private void updateChangeMarkers() {
		dirty = false;
		for (CredentialField field : fields) {
			boolean changed = !field.value.getText().equals(field.original);
			if (changed) {
				dirty = true;
			}
			if (field.labelWidget != null && !field.labelWidget.isDisposed()) {
				field.labelWidget.setText(field.label + (changed ? CHANGED_MARKER : ""));
			}
		}
		if (frame != null && !frame.isDisposed()) {
			frame.setText(dirty ? CREDENTIALS_TITLE + CHANGED_MARKER : CREDENTIALS_TITLE);
		}
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
	}

	/**
	 * Sizes all PIN/CAN/PUK rows to the tallest one, so the vertical spacing between them is uniform
	 * (equal to the PIN&harr;CAN spacing) even though the PIN row's "T-PIN" column makes it taller.
	 */
	private void equalizeRowHeights() {
		if (equalizingRows || credentialRows.isEmpty()) {
			return;
		}
		equalizingRows = true;
		try {
			fitCounterColumn();
			int max = 0;
			for (Composite row : credentialRows) {
				if (row == null || row.isDisposed() || !(row.getLayoutData() instanceof GridData gd)) {
					continue;
				}
				gd.heightHint = SWT.DEFAULT; // reset before measuring the natural height
				max = Math.max(max, row.computeSize(SWT.DEFAULT, SWT.DEFAULT).y);
			}
			for (Composite row : credentialRows) {
				if (row != null && !row.isDisposed() && row.getLayoutData() instanceof GridData gd) {
					gd.heightHint = max;
				}
			}
			frame.layout(true, true);
		} finally {
			equalizingRows = false;
		}
	}

	/**
	 * Gives the counter column the width of its widest caption, at least {@link #COUNTER_COLUMN_WIDTH}. The
	 * width is computed with the font the caption actually uses, so it fits on every platform. A fixed 100 px
	 * cuts "Reset Counter" off on GTK. The layout's natural width is not used because the cell also holds the
	 * field's validation message, which would widen the column to the length of its text.
	 *
	 * @return whether the width changed, i.e. the frame has to be laid out again
	 */
	private boolean fitCounterColumn() {
		int width = COUNTER_COLUMN_WIDTH;
		for (Label caption : counterCaptions) {
			if (!caption.isDisposed()) {
				width = Math.max(width, caption.computeSize(SWT.DEFAULT, SWT.DEFAULT, true).x);
			}
		}
		boolean changed = false;
		for (Composite cell : counterCells) {
			if (!cell.isDisposed() && cell.getLayoutData() instanceof GridData data && data.widthHint != width) {
				data.widthHint = width;
				changed = true;
			}
		}
		return changed;
	}

	/**
	 * Runs the field's checker and highlights it (yellow = warning, red = error) with a reason below;
	 * clears the highlight when valid.
	 */
	/**
	 * The checker of a counter field: digits only (otherwise an error), and for the PIN's tries left a warning
	 * above {@link Tr03110#PIN_RETRY_COUNTER}, see {@link #MORE_THAN_THREE_TRIES}.
	 */
	static ValueChecker counterChecker(byte passwordId) {
		NumberChecker digitsOnly = new NumberChecker(State.ERROR);
		if (Tr03110.ID_PIN != passwordId) {
			return digitsOnly;
		}
		return new AndChecker(digitsOnly,
				new MaxValueChecker(Tr03110.PIN_RETRY_COUNTER, MORE_THAN_THREE_TRIES, State.WARNING));
	}

	private FieldCheckResult validateField(CredentialField field) {
		if (field.checker == null || field.value.isDisposed()) {
			return FieldCheckResult.OK;
		}
		FieldCheckResult result = field.checker.check(field.value.getText());
		String reason = result.getReason();
		ValidatedInput.showFinding(field.warning, reason, result.getState());
		ValidatedInput.applyStateColours(field.value, result.getState());
		return result;
	}

	private void clearWarning(CredentialField field) {
		if (!field.value.isDisposed()) {
			// Drop a red/yellow highlight together with the message.
			ValidatedInput.applyFieldColours(field.value, editing);
		}
		ValidatedInput.showFinding(field.warning, "", null);
	}

	/**
	 * Builds one credential row with three columns: the editable value field (label + value +
	 * warning), a middle column (the "T-PIN" checkbox for the PIN row, an empty spacer otherwise), and
	 * the optional editable default retry/reset counter column (an empty spacer when absent). The
	 * fixed middle/counter columns keep the grabbing value fields identically sized across all rows.
	 */
	private void createCredentialRow(byte passwordId, String name, int valueLength, String retryLabelText) {
		Composite row = new Composite(frame, SWT.NONE);
		row.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		credentialRows.add(row);

		GridLayout rowLayout = new GridLayout(3, false);
		rowLayout.horizontalSpacing = 20;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		row.setLayout(rowLayout);

		// Column 1: the password value. The PIN is checked against the "T-PIN" checkbox (5 digits when
		// checked, else 6). CAN/PUK want digits (error) of a fixed length (wrong length = warning).
		ValueChecker valueChecker;
		if (Tr03110.ID_PIN == passwordId) {
			valueChecker = new PinChecker(this::isTPinChecked);
		} else {
			valueChecker = new AndChecker(new NumberChecker(State.ERROR),
					new LengthChecker(valueLength, valueLength, State.WARNING));
		}
		CredentialField valueField = createField(row, passwordId, name, false, true, valueChecker);
		if (Tr03110.ID_PIN == passwordId) {
			pinField = valueField;
		}

		// Column 2: the "T-PIN" checkbox, PIN row only. A spacer keeps other rows aligned.
		if (Tr03110.ID_PIN == passwordId) {
			createTPinCell(row);
		} else {
			createSpacer(row, T_PIN_COLUMN_WIDTH);
		}

		// Column 3: the PIN's tries left or the PUK's reset counter (see counterChecker). CAN has none.
		if (retryLabelText != null) {
			CredentialField counter = createField(row, passwordId, retryLabelText, true, false,
					counterChecker(passwordId));
			counterCaptions.add(counter.labelWidget);
			counterCells.add(counter.labelWidget.getParent());
		} else {
			counterCells.add(createSpacer(row, COUNTER_COLUMN_WIDTH));
		}
	}

	/**
	 * Builds the "T-PIN" column: a "T-PIN" header over a checkbox. In edit mode the checkbox is
	 * editable and controls the required PIN length (5 digits when checked, 6 otherwise). Toggling it
	 * re-validates the PIN. On load it is set from the loaded PIN length (see {@link #updateTPinFromPin()}).
	 */
	private void createTPinCell(Composite row) {
		Composite cell = new Composite(row, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridData cellData = new GridData(SWT.LEFT, SWT.TOP, false, false);
		cellData.widthHint = T_PIN_COLUMN_WIDTH;
		cell.setLayoutData(cellData);
		GridLayout cellLayout = new GridLayout(1, false);
		cellLayout.marginWidth = 0;
		cellLayout.marginHeight = 0;
		cellLayout.verticalSpacing = 4;
		cell.setLayout(cellLayout);

		Label header = new Label(cell, SWT.NONE);
		header.setText("T-PIN");
		header.setToolTipText("T-PIN or not: when checked the PIN must be 5 digits, otherwise 6.");
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		header.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		tPinCheckbox = new Button(cell, SWT.CHECK);
		tPinCheckbox.setToolTipText("T-PIN or not: when checked the PIN must be 5 digits, otherwise 6.");
		tPinCheckbox.setEnabled(false); // enabled only in edit mode (see setEditing)
		tPinCheckbox.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
		tPinCheckbox.addListener(SWT.Selection, e -> onTPinToggled());
	}

	/** @return whether the "T-PIN" checkbox is currently checked (drives the PIN's required length). */
	private boolean isTPinChecked() {
		return tPinCheckbox != null && !tPinCheckbox.isDisposed() && tPinCheckbox.getSelection();
	}

	/** Re-validates the PIN against the (now changed) required length when the "T-PIN" checkbox is toggled. */
	private void onTPinToggled() {
		if (updating) {
			return;
		}
		if (editing && pinField != null) {
			validateField(pinField);
			equalizeRowHeights();
			frame.layout(true, true);
			layout(true, true);
		}
		notifyChange();
	}

	/** Builds a fixed-width empty spacer cell, keeping the value columns aligned across rows. */
	private Composite createSpacer(Composite row, int width) {
		Composite spacer = new Composite(row, SWT.NONE);
		spacer.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridData spacerData = new GridData(SWT.LEFT, SWT.TOP, false, false);
		spacerData.widthHint = width;
		// An empty Composite is 64x64 by default. Without this its height would inflate its row.
		spacerData.heightHint = 0;
		spacer.setLayoutData(spacerData);
		return spacer;
	}

	/** Sets the "T-PIN" checkbox from the current PIN length (checked for a 5-digit T-PIN). Used on load/revert. */
	private void updateTPinFromPin() {
		if (tPinCheckbox != null && !tPinCheckbox.isDisposed() && pinField != null) {
			tPinCheckbox.setSelection(pinField.value.getText().length() == T_PIN_LENGTH);
		}
	}

	/**
	 * Builds a labelled editable field (label + value + warning below) inside a cell of the row and
	 * registers it. {@code grab == true} makes the value field grab the horizontal space, while counter
	 * fields use a fixed narrow width.
	 */
	private CredentialField createField(Composite row, byte passwordId, String label, boolean counter, boolean grab,
			ValueChecker checker) {
		Composite cell = new Composite(row, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		GridData cellData = grab ? new GridData(SWT.FILL, SWT.TOP, true, false) : new GridData(SWT.LEFT, SWT.TOP, false, false);
		if (!grab) {
			cellData.widthHint = COUNTER_COLUMN_WIDTH;
		}
		cell.setLayoutData(cellData);
		GridLayout cellLayout = new GridLayout(1, false);
		cellLayout.marginWidth = 0;
		cellLayout.marginHeight = 0;
		cellLayout.verticalSpacing = 4;
		cell.setLayout(cellLayout);

		String tooltip;
		if (!counter) {
			tooltip = label + " value.";
		} else if (LABEL_RESET_COUNT.equals(label)) {
			tooltip = "Number of remaining attempts to use the PUK for resetting the PIN retry counter.";
		} else {
			tooltip = "Number of remaining attempts to reset the PIN retry counter.";
		}
		Label fieldLabel = new Label(cell, SWT.NONE);
		fieldLabel.setText(label);
		fieldLabel.setToolTipText(tooltip);
		fieldLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		fieldLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		Text valueText = new Text(cell, SWT.SINGLE);
		valueText.setEditable(false);
		valueText.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData valueData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		if (counter) {
			valueData.widthHint = 60;
		}
		valueText.setLayoutData(valueData);

		// The reason with the symbol of the result in front of it (see ValidatedInput.createFinding).
		Label warning = ValidatedInput.createFinding(cell, new GridData(SWT.FILL, SWT.TOP, true, false));

		CredentialField field = new CredentialField(passwordId, label, counter, fieldLabel, valueText, warning, checker);
		fields.add(field);
		valueText.addListener(SWT.Modify, e -> onValueEdit(field));
		return field;
	}
}
