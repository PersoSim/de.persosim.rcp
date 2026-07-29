package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.simulator.SimulatorEventListener;

import de.persosim.simulator.PersoSim;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.protocols.Tr03110;

/**
 * Read-only, live status view of the PIN / CAN / PUK values and their retry/reset counters of the
 * running simulator (unlike the editable {@link CredentialPanel} embedded in
 * {@link RetrievedDataPanel}, which shows/edits the selected profile's default values).
 * <p>
 * Shown on the Simulation page. It reads the running card's {@link MasterFile} (via
 * {@code de.persosim.simulator.Activator.getSim().getMasterFile()}) and registers a
 * {@link SimulatorEventListener} so it refreshes after every processed APDU, e.g. when a wrong
 * password entered in Standard Reader mode decrements the corresponding counter. The frame is an SWT
 * {@link Group} titled "Credential Status".
 */
public class CredentialStatusPanel extends Composite {

	/** Placeholder shown when a value/counter is not available (e.g. simulator not running). */
	private static final String NOT_SET = "";
	/** Fixed width of the counter column. */
	private static final int COUNTER_COLUMN_WIDTH = 100;

	private final Group frame;
	private Text pinValue;
	private Text canValue;
	private Text pukValue;
	private Text pinRetry;
	private Text pukReset;
	/** Set by {@link #createRow} to the row's counter field (or {@code null}) so the caller can capture it. */
	private Text lastCounter;

	/** Name of the running profile, used in the "profile no longer usable" warning. */
	private String profileName = "";
	/** {@code true} while the PUK/reset-counter-exhausted warning has already been shown (re-arms at &gt; 0). */
	private boolean pukExhaustedWarned;

	/** Refreshes the status after every processed APDU (fired on the simulator thread). */
	private final SimulatorEventListener simulatorListener = event -> onSimulatorEvent();

	public CredentialStatusPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText("Credential Status");
		frame.setToolTipText("Live PIN / CAN / PUK counters of the running simulation");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "credentialsTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 10;
		frame.setLayout(frameLayout);

		pinValue = createRow("PIN", "Retries left");
		pinRetry = lastCounter;
		canValue = createRow("CAN", null);
		pukValue = createRow("PUK", "Reset Count");
		pukReset = lastCounter;

		PersoSim sim = runningSim();
		if (sim != null) {
			sim.addEventListener(simulatorListener);
		}
		addDisposeListener(e -> {
			PersoSim current = runningSim();
			if (current != null) {
				current.removeEventListener(simulatorListener);
			}
		});

		refresh();
	}

	/**
	 * Sets the profile name shown in the "profile no longer usable" warning.
	 *
	 * @param name the running profile's name, or {@code null}
	 */
	public void setProfileName(String name) {
		this.profileName = name == null ? "" : name;
	}

	/**
	 * Reads the running card's current PIN/CAN/PUK values and counters and updates the fields. Safe to
	 * call when the simulator is not running (shows empty).
	 */
	public void refresh() {
		if (isDisposed()) {
			return;
		}
		PersoSim sim = runningSim();
		MasterFile mf = sim == null ? null : sim.getMasterFile();
		setValue(pinValue, mf == null ? null : ProfileHelper.getPasswordFromMasterFile(mf, Tr03110.ID_PIN));
		setValue(canValue, mf == null ? null : ProfileHelper.getPasswordFromMasterFile(mf, Tr03110.ID_CAN));
		setValue(pukValue, mf == null ? null : ProfileHelper.getPasswordFromMasterFile(mf, Tr03110.ID_PUK));
		// The perso argument of these getters is unused. Only the MasterFile matters.
		setCounter(pinRetry, mf == null ? null : ProfileHelper.getPinRetryCounterFromMasterFile(mf, null));
		// "Reset Count" = the PIN object's reset retry counter (the PUK/unblock allowance): it is the
		// one the simulator decrements on Reset Retry Counter / Unblock (PinProtocol) and whose
		// exhaustion makes the profile unusable.
		Integer pukResetValue = mf == null ? null : ProfileHelper.getResetRetryCounterFromMasterFile(mf, null, Tr03110.ID_PIN);
		setCounter(pukReset, pukResetValue);
		frame.layout(true, true);
		layout(true, true);
		maybeWarnProfileUnusable(pukResetValue);
	}

	/**
	 * Shows a one-time warning when the PUK/reset counter has reached 0. The profile can then no
	 * longer be used. The warning re-arms once the counter is above 0 (or absent) again.
	 *
	 * @param pukResetCounter the current PUK/reset counter, or {@code null} if not present
	 */
	private void maybeWarnProfileUnusable(Integer pukResetCounter) {
		if (pukResetCounter != null && pukResetCounter == 0) {
			if (!pukExhaustedWarned) {
				pukExhaustedWarned = true;
				String name = (profileName == null || profileName.isBlank()) ? "the selected profile"
						: "'" + profileName + "'";
				org.eclipse.jface.dialogs.MessageDialog.openWarning(getShell(), "Profile no longer usable",
						"The PUK/reset counter of profile " + name + " has reached 0.\n\n"
								+ "This profile can no longer be used.");
			}
		} else {
			pukExhaustedWarned = false;
		}
	}

	private void onSimulatorEvent() {
		if (isDisposed()) {
			return;
		}
		getDisplay().asyncExec(() -> {
			if (!isDisposed()) {
				refresh();
			}
		});
	}

	private PersoSim runningSim() {
		de.persosim.simulator.Activator activator = de.persosim.simulator.Activator.getDefault();
		return activator == null ? null : activator.getSim();
	}

	private void setValue(Text field, String value) {
		String text = value == null ? NOT_SET : value;
		field.setText(text);
		field.setToolTipText(text);
	}

	private void setCounter(Text field, Integer counter) {
		String text = counter == null ? NOT_SET : Integer.toString(counter);
		field.setText(text);
		field.setToolTipText(text);
	}

	/**
	 * Builds one read-only row (label + value, plus a fixed counter column when {@code counterLabel}
	 * is non-{@code null}, otherwise a spacer). Returns the value field. The counter field (or
	 * {@code null}) is exposed via {@link #lastCounter}.
	 */
	private Text createRow(String name, String counterLabel) {
		Composite row = new Composite(frame, SWT.NONE);
		row.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout rowLayout = new GridLayout(2, false);
		rowLayout.horizontalSpacing = 20;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		row.setLayout(rowLayout);

		Text value = createReadOnlyField(row, name, true);
		if (counterLabel != null) {
			lastCounter = createReadOnlyField(row, counterLabel, false);
		} else {
			lastCounter = null;
			Composite spacer = new Composite(row, SWT.NONE);
			spacer.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
			GridData spacerData = new GridData(SWT.LEFT, SWT.TOP, false, false);
			spacerData.widthHint = COUNTER_COLUMN_WIDTH;
			// An empty Composite is 64x64 by default. Without this its height would inflate the row and
			// make the gap below it look bigger than between the other rows.
			spacerData.heightHint = 0;
			spacer.setLayoutData(spacerData);
		}
		return value;
	}

	/** Builds a labelled read-only text field inside a cell of the row. */
	private Text createReadOnlyField(Composite row, String label, boolean grab) {
		Composite cell = new Composite(row, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridData cellData = grab ? new GridData(SWT.FILL, SWT.TOP, true, false)
				: new GridData(SWT.LEFT, SWT.TOP, false, false);
		if (!grab) {
			cellData.widthHint = COUNTER_COLUMN_WIDTH;
		}
		cell.setLayoutData(cellData);
		GridLayout cellLayout = new GridLayout(1, false);
		cellLayout.marginWidth = 0;
		cellLayout.marginHeight = 0;
		cellLayout.verticalSpacing = 4;
		cell.setLayout(cellLayout);

		Label fieldLabel = new Label(cell, SWT.NONE);
		fieldLabel.setText(label);
		fieldLabel.setToolTipText(label);
		fieldLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		fieldLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		Text field = new Text(cell, SWT.SINGLE | SWT.READ_ONLY);
		field.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData fieldData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		if (!grab) {
			fieldData.widthHint = 60;
		}
		field.setLayoutData(fieldData);
		return field;
	}
}
