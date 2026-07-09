package de.persosim.rcp.wizard;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.rcp.checkers.FieldCheckResult;
import de.persosim.rcp.checkers.NumberChecker;
import de.persosim.rcp.checkers.TextFieldChecker;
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
 * passwords via {@link PersonalizationHelper#setPasswordInMasterFile}, counters (as the default
 * value) via {@link PersonalizationHelper#setDefaultRetryCounterInMasterFile}. Row labels/values use
 * the same e4 CSS classes as the {@link EIDPanel} ({@code fieldHeader} / {@code fieldValue}).
 */
public class CredentialPanel extends Composite implements ProfileSectionPanel {

	/** Placeholder shown for a password/counter that is not present in the profile. */
	private static final String NOT_SET = "";

	/** An editable field: either a PIN/CAN/PUK password or its default retry/reset counter. */
	private static final class CredentialField {
		private final byte passwordId;
		private final String label;
		private final boolean counter; // true = default retry/reset counter, false = password value
		private final Text value;
		private final Label warning;
		private final TextFieldChecker checker;
		private String original = "";

		private CredentialField(byte passwordId, String label, boolean counter, Text value, Label warning,
				TextFieldChecker checker) {
			this.passwordId = passwordId;
			this.label = label;
			this.counter = counter;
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
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText("Credentials");
		frame.setToolTipText("PIN / CAN / PUK values and their retry counters of the selected profile");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "credentialsTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 10;
		frame.setLayout(frameLayout);

		// Build the three rows once. Values are (re)filled by update(). Every editable field carries a
		// NumberChecker (digit-only) for now.
		createCredentialRow(Tr03110.ID_PIN, "PIN:", "Retries left:");
		createCredentialRow(Tr03110.ID_CAN, "CAN:", null); // CAN has no reset counter
		createCredentialRow(Tr03110.ID_PUK, "PUK:", "Reset Count:");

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
					Integer counter = PersonalizationHelper.getDefaultRetryCounterFromMasterFile(perso, field.passwordId);
					text = counter == null ? NOT_SET : Integer.toString(counter);
				} else {
					String value = PersonalizationHelper.getPasswordFromMasterFile(perso, field.passwordId);
					text = value == null ? NOT_SET : value;
				}
				field.value.setText(text);
				field.value.setToolTipText(text);
				field.original = text;
			}
		} finally {
			updating = false;
		}
		dirty = false;
		frame.layout(true, true);
		layout(true, true);
	}

	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		Color bg = getDisplay().getSystemColor(editing ? SWT.COLOR_LIST_BACKGROUND : SWT.COLOR_WIDGET_BACKGROUND);
		for (CredentialField field : fields) {
			field.value.setEditable(editing);
			field.value.setBackground(bg);
			if (editing) {
				validateField(field);
			} else {
				clearWarning(field);
			}
		}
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
		dirty = false;
		frame.layout(true, true);
		layout(true, true);
	}

	@Override
	public void revertInvalidFields() {
		updating = true;
		try {
			for (CredentialField field : fields) {
				if (field.checker != null && field.checker.check(field.value).getState() == FieldCheckResult.State.ERROR) {
					field.value.setText(field.original);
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
				return PersonalizationHelper.setDefaultRetryCounterInMasterFile(perso, field.passwordId,
						Integer.parseInt(current.trim()));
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
		dirty = false;
	}

	/** Reacts to a value edit: recomputes the dirty state, revalidates while editing, and notifies. */
	private void onValueEdit(CredentialField field) {
		if (updating) {
			return;
		}
		recomputeDirty();
		if (editing) {
			validateField(field);
			frame.layout(true, true);
			layout(true, true);
		}
		notifyChange();
	}

	private void recomputeDirty() {
		dirty = false;
		for (CredentialField field : fields) {
			if (!field.value.getText().equals(field.original)) {
				dirty = true;
				break;
			}
		}
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
	}

	/**
	 * Runs the field's checker and highlights it (yellow = warning, red = error) with a reason below;
	 * clears the highlight when valid.
	 */
	private FieldCheckResult validateField(CredentialField field) {
		if (field.checker == null || field.value.isDisposed()) {
			return FieldCheckResult.OK;
		}
		FieldCheckResult result = field.checker.check(field.value);
		String reason = result.getReason();
		boolean show = !reason.isEmpty();
		if (field.warning != null && !field.warning.isDisposed()) {
			field.warning.setText(reason);
			field.warning.setToolTipText(show ? reason : null);
			field.warning.setVisible(show);
			if (field.warning.getLayoutData() instanceof GridData gd) {
				gd.exclude = !show;
			}
		}
		switch (result.getState()) {
		case ERROR:
			field.value.setBackground(getDisplay().getSystemColor(SWT.COLOR_RED));
			break;
		case WARNING:
			field.value.setBackground(getDisplay().getSystemColor(SWT.COLOR_YELLOW));
			break;
		case OK:
		default:
			field.value.setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
			break;
		}
		return result;
	}

	private void clearWarning(CredentialField field) {
		if (field.warning != null && !field.warning.isDisposed()) {
			field.warning.setText("");
			field.warning.setToolTipText(null);
			field.warning.setVisible(false);
			if (field.warning.getLayoutData() instanceof GridData gd) {
				gd.exclude = true;
			}
		}
	}

	/**
	 * Builds one credential row: label + editable value field + warning, plus an optional editable
	 * default retry/reset counter column. Both editable fields are registered.
	 */
	private void createCredentialRow(byte passwordId, String name, String retryLabelText) {
		Composite row = new Composite(frame, SWT.NONE);
		row.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout rowLayout = new GridLayout(2, false);
		rowLayout.horizontalSpacing = 20;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		row.setLayout(rowLayout);

		createField(row, passwordId, name, false, true);

		// CAN has no reset counter, so its row shows no retry/reset field. The (empty) column is kept
		// so the CAN value field has the same width as PIN and PUK.
		if (retryLabelText != null) {
			createField(row, passwordId, retryLabelText, true, false);
		} else {
			Composite spacer = new Composite(row, SWT.NONE);
			spacer.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
			GridData spacerData = new GridData(SWT.LEFT, SWT.TOP, false, false);
			spacerData.widthHint = 100;
			spacer.setLayoutData(spacerData);
		}
	}

	/**
	 * Builds a labelled editable field (label + value + warning below) inside a cell of the row and
	 * registers it. {@code grab == true} makes the value field grab the horizontal space, while counter
	 * fields use a fixed narrow width.
	 */
	private void createField(Composite row, byte passwordId, String label, boolean counter, boolean grab) {
		Composite cell = new Composite(row, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridData cellData = grab ? new GridData(SWT.FILL, SWT.TOP, true, false) : new GridData(SWT.LEFT, SWT.TOP, false, false);
		if (!grab) {
			cellData.widthHint = 100;
		}
		cell.setLayoutData(cellData);
		GridLayout cellLayout = new GridLayout(1, false);
		cellLayout.marginWidth = 0;
		cellLayout.marginHeight = 0;
		cellLayout.verticalSpacing = 4;
		cell.setLayout(cellLayout);

		Label fieldLabel = new Label(cell, SWT.NONE);
		fieldLabel.setText(label);
		fieldLabel.setToolTipText(counter ? "Number of remaining attempts to reset the retry counter." : label + " value.");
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

		Label warning = new Label(cell, SWT.WRAP);
		warning.setForeground(getDisplay().getSystemColor(SWT.COLOR_RED));
		GridData warningData = new GridData(SWT.FILL, SWT.TOP, true, false);
		warningData.exclude = true;
		warning.setLayoutData(warningData);
		warning.setVisible(false);

		CredentialField field = new CredentialField(passwordId, label, counter, valueText, warning, new NumberChecker());
		fields.add(field);
		valueText.addListener(SWT.Modify, e -> onValueEdit(field));
	}
}
