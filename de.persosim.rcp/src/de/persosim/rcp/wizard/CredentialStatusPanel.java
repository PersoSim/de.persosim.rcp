package de.persosim.rcp.wizard;

import java.util.Objects;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.simulator.SimulatorEventListener;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.PersoSim;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.protocols.Tr03110;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;

/**
 * Read-only status view of the PIN / CAN / PUK credentials on the Simulation page (unlike the editable
 * {@link CredentialPanel} embedded in {@link RetrievedDataPanel}, which writes the profile).
 * <p>
 * Everything hinges on the selected profile: without one the panel stays empty. With a profile the
 * values are shown as a (constant) property of that profile, while the retry/reset
 * counters (the PIN's retries left and the PUK's reset counter) are the live state and therefore come
 * from the running simulator's {@link MasterFile}
 * (via {@code de.persosim.simulator.Activator.getSim().getMasterFile()}), falling back to the profile's
 * own counters while no simulation is running. The fallback also applies before the start, since the
 * in-process simulator already runs with its own default profile then. A registered
 * {@link SimulatorEventListener} refreshes the panel after a processed APDU, e.g. when a wrong password
 * entered in Standard Reader mode decrements a counter. Such an event only triggers a look at the
 * card: the fields are rewritten only when the status differs from the display, so the many APDUs that
 * change no credential leave the panel untouched. The frame is an SWT {@link Group} titled
 * "Credential Status".
 */
public class CredentialStatusPanel extends Composite {

	private static final String RIGHT_PANEL = "rightPanel";
	/** Placeholder shown when a value/counter is not available (e.g. simulator not running). */
	private static final String NOT_SET = "";

	private final Group frame;
	private Text pinValue;
	private Text canValue;
	private Text pukValue;
	private Text pinRetry;
	private Text pukReset;
	/** Set by {@link #createRow} to the row's counter field (or {@code null}) so the caller can capture it. */
	private Text lastCounter;

	/**
	 * The selected profile. It decides whether anything is shown at all and supplies the (constant)
	 * PIN/CAN/PUK values; {@code null} means "no profile selected" and the panel stays empty.
	 */
	private Personalization perso;
	/** Set by the remote control while one of its calls runs (see {@code PersoSimRemoteControlImpl}). */
	private static final String PREF_NON_INTERACTIVE = "PREF_NON_INTERACTIVE";
	/** Title of the report shown once the PUK is used up. */
	private static final String PUK_USED_UP_TITLE = "PUK used up";
	/**
	 * The text of that report. It says nothing about the profile: a card whose PUK is used up stays usable
	 * (PACE with PIN, CAN or MRZ still works). Only the PUK itself is forfeit, so a blocked PIN can no longer
	 * be unblocked (the card answers 6982 to the unblocking, which a terminal reports as "PUK used up").
	 */
	static final String PUK_USED_UP_MESSAGE = "The PUK Reset Counter has reached 0.\n\n"
			+ "The PUK is used up, so the PIN cannot be unblocked any more.";
	/** {@code true} while the PUK/reset-counter-exhausted warning has already been shown (re-arms at &gt; 0). */
	private boolean pukExhaustedWarned;
	/** What is currently on screen. A refresh that reads the same status changes nothing. */
	private Status shown = Status.EMPTY;
	/** Set while a refresh is already posted to the UI thread, so an APDU burst collapses into one. */
	private volatile boolean refreshPending;
	/**
	 * Set when an APDU was processed during a call of the remote control (PersoSimController): the refresh it
	 * causes reports a used-up PUK in the log only, since nobody may be at the screen to answer a dialog.
	 */
	private volatile boolean changedDuringRemoteCall;
	/**
	 * Whether the counters may be read from the running simulator. The in-process simulator runs from
	 * application startup with its own default profile, so before "Start Simulation" its card is not
	 * the selected profile. The counters then have to come from the profile, otherwise the panel would show
	 * the default card's state (an empty "Reset Counter", for instance).
	 */
	private boolean simulationRunning;

	/** Refreshes the status after every processed APDU (fired on the simulator thread). */
	private final SimulatorEventListener simulatorListener = event -> onSimulatorEvent();

	public CredentialStatusPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText("Credential Status");
		frame.setToolTipText("Live PIN / CAN / PUK counters of the running simulation");
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "credentialsTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		// One grid for all three rows: value | counter. The counter column takes the width of its widest caption,
		// computed by the layout with the font the stylesheet set, so "Reset Counter" is never cut off. A fixed
		// width of 100 px cuts it off on GTK, where the caption is wider than on Windows.
		GridLayout frameLayout = new GridLayout(2, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 10;
		frameLayout.horizontalSpacing = 20;
		frame.setLayout(frameLayout);

		pinValue = createRow("PIN", "Retries left");
		pinRetry = lastCounter;
		canValue = createRow("CAN", null);
		pukValue = createRow("PUK", "Reset Counter");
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
	 * Sets the selected profile whose PIN/CAN/PUK values are shown.
	 *
	 * @param perso the selected personalization, or {@code null} for "no profile selected"
	 */
	public void setPerso(Personalization perso) {
		this.perso = perso;
	}

	/**
	 * Tells the panel whether a simulation is running, i.e. whether the running card is the selected
	 * profile. Only then are the counters read from the simulator. Before the start they come from the
	 * profile, so its initial values are shown right away.
	 *
	 * @param running whether the simulation is running
	 */
	public void setSimulationRunning(boolean running) {
		this.simulationRunning = running;
	}

	/**
	 * Reads the current status and shows it, but only if it differs from the display. The simulator reports
	 * every processed APDU, and most of them change no credential. Rewriting the fields for each of them
	 * would repaint (and re-layout) the panel for nothing.
	 */
	public void refresh() {
		refresh(false);
	}

	/**
	 * The same, for a change caused by a command (a profile loaded by the PersoSimController): a used-up PUK
	 * is then reported in the log, not in a dialog.
	 *
	 * @param causedByCommand whether a command caused the change
	 */
	public void refresh(boolean causedByCommand) {
		if (isDisposed()) {
			return;
		}
		boolean quiet = causedByCommand || changedDuringRemoteCall;
		changedDuringRemoteCall = false;
		Status current = readStatus();
		if (current.equals(shown)) {
			// Unchanged: leave the fields (and the layout) alone.
			return;
		}
		apply(shown, current);
		shown = current;
		maybeWarnPukUsedUp(current.pukReset(), quiet);
	}

	/**
	 * @return the status to show: the PIN/CAN/PUK values as a (constant) property of the selected profile
	 *         and the counters as the live state from {@link #counterSource}; {@link Status#EMPTY} without a
	 *         profile, so no value of an earlier profile stays on screen
	 */
	private Status readStatus() {
		if (perso == null) {
			return Status.EMPTY;
		}
		MasterFile profileMasterFile = PersonalizationHelper.getMasterFile(perso);
		PersoSim sim = runningSim();
		MasterFile counterSource = counterSource(simulationRunning, sim == null ? null : sim.getMasterFile(),
				profileMasterFile);
		if (counterSource == null) {
			// counterSource(...) falls back to the profile's master file, so null here means there is
			// neither a running simulation nor a profile, and nothing to show.
			return Status.EMPTY;
		}
		// The perso argument of the counter getters is unused. Only the MasterFile matters. "Reset Counter" is
		// the PUK's own reset retry counter, i.e. how often the PUK may still be used. The simulator
		// decrements it on the addressed object (PinProtocol).
		return new Status(
				passwordOrNull(profileMasterFile, Tr03110.ID_PIN),
				passwordOrNull(profileMasterFile, Tr03110.ID_CAN),
				passwordOrNull(profileMasterFile, Tr03110.ID_PUK),
				ProfileHelper.getPinRetryCounterFromMasterFile(counterSource, null),
				ProfileHelper.getResetRetryCounterFromMasterFile(counterSource, null, Tr03110.ID_PUK));
	}

	/** The password from the master file, or {@code null} when there is no profile master file. */
	private static String passwordOrNull(MasterFile masterFile, byte passwordId) {
		return masterFile == null ? null : ProfileHelper.getPasswordFromMasterFile(masterFile, passwordId);
	}

	/**
	 * Writes only the values that differ into the fields and re-lays out the panel.
	 *
	 * @param previous the values currently displayed
	 * @param current  the values to display
	 */
	private void apply(Status previous, Status current) {
		if (!Objects.equals(previous.pin(), current.pin())) {
			setValue(pinValue, current.pin());
		}
		if (!Objects.equals(previous.can(), current.can())) {
			setValue(canValue, current.can());
		}
		if (!Objects.equals(previous.puk(), current.puk())) {
			setValue(pukValue, current.puk());
		}
		if (!Objects.equals(previous.pinRetries(), current.pinRetries())) {
			setCounter(pinRetry, current.pinRetries());
		}
		if (!Objects.equals(previous.pukReset(), current.pukReset())) {
			setCounter(pukReset, current.pukReset());
		}
		frame.layout(true, true);
		layout(true, true);
	}

	/**
	 * What the panel shows: the credential values plus the two counters. Comparing one of these against the
	 * displayed one is how a refresh decides whether anything has to be updated at all.
	 *
	 * @param pin         the PIN, or {@code null} if not available
	 * @param can         the CAN, or {@code null} if not available
	 * @param puk         the PUK, or {@code null} if not available
	 * @param pinRetries  the PIN's remaining retries, or {@code null} if not available
	 * @param pukReset    the PUK's remaining uses, or {@code null} if the profile has no such counter
	 */
	private record Status(String pin, String can, String puk, Integer pinRetries, Integer pukReset) {

		/** The empty status, shown without a selected profile. */
		private static final Status EMPTY = new Status(null, null, null, null, null);
	}

	/**
	 * Where the counters are read from: the running card while a simulation is running (the live state,
	 * independent of the profile's initial values), and the selected profile otherwise, which is the base
	 * right after loading a profile and again after a stop. The profile is also the fallback while a
	 * simulation is flagged as running but has no card (yet).
	 *
	 * @param simulationRunning whether the running card is the selected profile
	 * @param liveMasterFile    the running card's MasterFile, or {@code null}
	 * @param profileMasterFile the selected profile's MasterFile, or {@code null}
	 * @return the MasterFile the counters are read from, or {@code null} if there is none
	 */
	static MasterFile counterSource(boolean simulationRunning, MasterFile liveMasterFile,
			MasterFile profileMasterFile) {
		if (simulationRunning && liveMasterFile != null) {
			return liveMasterFile;
		}
		return profileMasterFile;
	}

	/**
	 * Reports once that the PUK's reset counter has reached 0: the PUK is then used up and the PIN cannot be
	 * unblocked, while the card itself stays usable. Hence a warning, not an error. The
	 * report re-arms once the counter is above 0 (or absent) again, i.e. for the next profile.
	 *
	 * @param pukResetCounter the current PUK reset counter, or {@code null} if the profile has none
	 */
	private void maybeWarnPukUsedUp(Integer pukResetCounter, boolean quiet) {
		if (pukResetCounter != null && pukResetCounter == 0) {
			if (!pukExhaustedWarned) {
				pukExhaustedWarned = true;
				if (quiet) {
					BasicLogger.log(CredentialStatusPanel.class, PUK_USED_UP_TITLE + ": "
							+ PUK_USED_UP_MESSAGE.replace("\n\n", " "), LogLevel.WARN);
				} else {
					ThemedMessageDialog.openWarning(getShell(), PUK_USED_UP_TITLE, PUK_USED_UP_MESSAGE);
				}
			}
		} else {
			pukExhaustedWarned = false;
		}
	}

	private void onSimulatorEvent() {
		// Asked here, on the simulator's thread: the remote control is non-interactive only while its call
		// runs, and the refresh below comes later.
		if (Boolean.parseBoolean(PersoSimPreferenceManager.getPreference(PREF_NON_INTERACTIVE))) {
			changedDuringRemoteCall = true;
		}
		if (isDisposed() || refreshPending) {
			return;
		}
		refreshPending = true;
		getDisplay().asyncExec(() -> {
			refreshPending = false;
			if (!isDisposed()) {
				// Reads the status and updates the fields only where a value really changed.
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
	 * Builds one read-only row of the frame's grid (label + value, plus a counter in the second column when
	 * {@code counterLabel} is non-{@code null}, otherwise an empty cell). Returns the value field. The counter
	 * field (or {@code null}) is exposed via {@link #lastCounter}.
	 */
	private Text createRow(String name, String counterLabel) {
		Text value = createReadOnlyField(frame, name, true);
		if (counterLabel != null) {
			lastCounter = createReadOnlyField(frame, counterLabel, false);
		} else {
			lastCounter = null;
			Composite spacer = new Composite(frame, SWT.NONE);
			spacer.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
			GridData spacerData = new GridData(SWT.LEFT, SWT.TOP, false, false);
			// An empty Composite is 64x64 by default. Without this it would widen the counter column and
			// inflate the row. The column's width comes from the two counter captions.
			spacerData.widthHint = 0;
			spacerData.heightHint = 0;
			spacer.setLayoutData(spacerData);
		}
		return value;
	}

	/** Builds a labelled read-only text field inside a cell of the row. */
	private Text createReadOnlyField(Composite row, String label, boolean grab) {
		Composite cell = new Composite(row, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		// The counter cell has no width of its own: its caption decides, so the column fits the widest one.
		GridData cellData = grab ? new GridData(SWT.FILL, SWT.TOP, true, false)
				: new GridData(SWT.FILL, SWT.TOP, false, false);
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
		// The live status is shown, never edited, so it looks like every other field that cannot be typed
		// in (the surface comes from the stylesheet's Text.readOnly).
		ValidatedInput.applyFieldColours(field, false);
		GridData fieldData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		if (!grab) {
			fieldData.widthHint = 60;
		}
		field.setLayoutData(fieldData);
		return field;
	}
}
