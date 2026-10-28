package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

import de.persosim.driver.connector.ui.checkers.CheckableTechnology;
import de.persosim.driver.connector.ui.checkers.ValidatedConfiguration;
import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.driver.connector.ui.parts.ConfigVirtualDriverComposite;
import de.persosim.driver.connector.ui.parts.ReaderPart;
import de.persosim.rcp.utils.PreferencesHelper;
import de.persosim.remoteifd.ui.parts.ConfigRemoteIfdComposite;
import de.persosim.simulator.adapter.socket.ui.parts.ConfigCLVerifyAComposite;
import de.persosim.simulator.adapter.socket.ui.parts.ConfigVSmartcardComposite;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.preferences.PreferenceConstants;

public class TechnologySelection extends Composite {

	private static final String VIRTUAL_PCSC_DRIVER = "Virtual PCSC Driver";
	private static final String REMOTE_IFD = "Remote IFD";
	private static final String VSMARTCARD = "VSmartcard";
	private static final String CL_VERIFY_A = "CL Verify A";
	private static final String BASIC_READER = "Basic Reader";
	private static final String STANDARD_READER = "Standard Reader";

	/**
	 * After switching between Basic and Standard Reader of the Virtual PCSC Driver or of Remote IFD, or between
	 * these two technologies, the application has to find the card in the other reader. An application using
	 * the reader may keep the reader type it found while a process runs. The AusweisApp, for instance, decides
	 * whether a reader performs PACE itself when it adds the reader. It adds a PC/SC reader in
	 * {@code PcscReader::init} and drops it again whenever it stops searching
	 * ({@code PcscReaderManagerPlugin::stopScan}). It adds a Remote IFD reader from the first status of a
	 * connection ({@code IfdReader}), connecting anew to a paired device that announces itself while it searches
	 * ({@code RemoteIfdReaderManagerPlugin}). PersoSim ends a Remote IFD connection on the switch and
	 * announces itself again when the simulation starts. A process started anew therefore sees the new type.
	 */
	static final String READER_TYPE_HINT = "Reader changed: start the simulation, then cancel the running"
			+ " process in the application using the reader (e.g. the AusweisApp) and start it again, so that it"
			+ " uses the new reader and reads its type.";

	private Composite leftComposite;
	private Composite rightPanel;
	private Composite virtualOptionsComposite;
	private Composite remoteOptionsComposite;

	private ConfigRemoteIfdComposite remoteIfdComposite;
	/** The configuration composite currently shown, if its fields are validated; {@code null} for none. */
	private ValidatedConfiguration activeConfiguration;



	private Button buttonVirtualPCSCDriver;
	private Button butonRemoteIFD;
	private Button buttonVSmartcard;
	private Button buttonCLVerifyA;

	private Button buttonBasicReaderVirtual;
	private Button buttonStandardReaderVirtual;
	private Button buttonBasicReaderRemoteIFD;
	private Button buttonStandardReaderRemoteIFD;

	/** Below the reader options of each technology: what the AusweisApp needs after a change of reader type. */
	private Label virtualReaderTypeHint;
	private Label remoteReaderTypeHint;

	private final ProcessWizard wizard;

	public TechnologySelection(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;
		// No horizontal margin of its own (the GridLayout default is 5): the content then lines up exactly
		// with the grey boxes above/below, whose inset comes from the wizard's own margin. The vertical
		// margin stays at the default, so the spacing above/below is unchanged.
		GridLayout pageLayout = new GridLayout(1, false);
		pageLayout.marginWidth = 0;
		this.setLayout(pageLayout);

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = ProcessWizard.LEFT_AREA_SPACING;
		topLayout.marginWidth = ProcessWizard.PAGE_MARGIN_WIDTH;
		topLayout.marginHeight = ProcessWizard.PAGE_MARGIN_HEIGHT;
		topComposite.setLayout(topLayout);

		createLeftPanel(topComposite);
		createRightPanel(topComposite);

		SelectionAdapter mainSelectionListener = new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				ReaderPart readerPart = wizard.getReaderPart();
				PreferenceConstants.ReaderType readerTypeBefore = PreferencesHelper.getReaderType();
				String commTypeBefore = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
				// Cleanly stop the old technology so only one is ever active.
				readerPart.switchReaderType(PreferenceConstants.ReaderType.NONE, null, false);
				updateSubOptions();
				updateRightPanel();
				// Persist comm/reader type for the newly selected technology first, then
				// switch the reader to that technology (Remote IFD, Virtual PCSC
				// Driver, VSmartcard or CL Verify A).
				updateWizardTechnology(true);
				PreferenceConstants.ReaderType readerTypeAfter = PreferencesHelper.getReaderType();
				showReaderTypeHint(commTypeBefore, readerTypeBefore, readerTypeAfter);
				readerPart.switchReaderType(readerTypeAfter, PreferencesHelper.getComm(), true);
			}
		};

		buttonVirtualPCSCDriver.addSelectionListener(mainSelectionListener);
		butonRemoteIFD.addSelectionListener(mainSelectionListener);
		buttonVSmartcard.addSelectionListener(mainSelectionListener);
		buttonCLVerifyA.addSelectionListener(mainSelectionListener);

		for (Control c : virtualOptionsComposite.getChildren()) {
			if (c instanceof Button b) {
				b.addSelectionListener(mainSelectionListener);
			}
		}

		for (Control c : remoteOptionsComposite.getChildren()) {
			if (c instanceof Button b) {
				b.addSelectionListener(mainSelectionListener);
			}
		}

		updateSubOptions();
		updateRightPanel();
	}

	public void init() {
		String lastCommType = PreferencesHelper.getComm().getName();
		switch (lastCommType) {
		case PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET:
			butonRemoteIFD.setSelection(true);
			break;
		case PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD:
			buttonVSmartcard.setSelection(true);
			break;
		case PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA:
			buttonCLVerifyA.setSelection(true);
			break;
		default:
		case PreferenceConstants.PREF_COMM_TYPE_VIRTUAL:
			buttonVirtualPCSCDriver.setSelection(true);
			break;
		}

		PreferenceConstants.ReaderType lastReaderType = PreferencesHelper.getReaderType();
		switch (lastReaderType) {
		case STANDARD:
			if (buttonVirtualPCSCDriver.getSelection())
				buttonStandardReaderVirtual.setSelection(true);
			else if (butonRemoteIFD.getSelection())
				buttonStandardReaderRemoteIFD.setSelection(true);
			break;
		default:
		case BASIC:
			if (buttonVirtualPCSCDriver.getSelection())
				buttonBasicReaderVirtual.setSelection(true);
			else if (butonRemoteIFD.getSelection())
				buttonBasicReaderRemoteIFD.setSelection(true);
			break;
		}

		updateSubOptions();
		updateWizardTechnology(false);
		updateRightPanel();
	}

	private void createLeftPanel(Composite parent) {
		// A panel class of its own, so the stylesheet reaches it by element name (see WizardLeftPanel).
		leftComposite = new WizardLeftPanel(parent, SWT.BORDER);
		// Without a heightHint the panel takes only the height its radios (plus the sub-options currently
		// shown, see updateSubOptions) actually need.
		GridData leftData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		leftData.widthHint = ProcessWizard.LEFT_AREA_WIDTH;
		leftComposite.setLayoutData(leftData);
		leftComposite.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "leftPanel");

		GridLayout leftLayout = new GridLayout(1, false);
		leftLayout.verticalSpacing = 10;
		leftLayout.marginWidth = 15;
		leftLayout.marginHeight = 15;
		leftComposite.setLayout(leftLayout);

		buttonVirtualPCSCDriver = new Button(leftComposite, SWT.RADIO);
		buttonVirtualPCSCDriver.setText(VIRTUAL_PCSC_DRIVER);
		buttonVirtualPCSCDriver.setToolTipText("Use virtual PC/SC driver.");

		virtualOptionsComposite = new Composite(leftComposite, SWT.NONE);
		// Filling the panel's width, so the reader type hint below the options can wrap within it.
		GridData virtualData = new GridData(SWT.FILL, SWT.TOP, true, false);
		virtualOptionsComposite.setLayoutData(virtualData);
		virtualOptionsComposite.setToolTipText("Reader options for the virtual PC/SC driver.");

		GridLayout virtualLayout = new GridLayout(1, false);
		virtualLayout.marginWidth = 20;
		virtualLayout.marginHeight = 0;
		virtualLayout.verticalSpacing = 6;
		virtualOptionsComposite.setLayout(virtualLayout);

		buttonBasicReaderVirtual = new Button(virtualOptionsComposite, SWT.RADIO);
		buttonBasicReaderVirtual.setText(BASIC_READER);
		buttonBasicReaderVirtual.setToolTipText("Use the basic reader.");

		buttonStandardReaderVirtual = new Button(virtualOptionsComposite, SWT.RADIO);
		buttonStandardReaderVirtual.setText(STANDARD_READER);
		buttonStandardReaderVirtual.setToolTipText("Use the standard reader.");

		virtualReaderTypeHint = ValidatedInput.createMessageLabel(virtualOptionsComposite, 0, 1);

		butonRemoteIFD = new Button(leftComposite, SWT.RADIO);
		butonRemoteIFD.setText(REMOTE_IFD);
		butonRemoteIFD.setToolTipText("Use a remote IFD connection.");

		remoteOptionsComposite = new Composite(leftComposite, SWT.NONE);
		GridData remoteData = new GridData(SWT.FILL, SWT.TOP, true, false);
		remoteOptionsComposite.setLayoutData(remoteData);
		remoteOptionsComposite.setToolTipText("Reader options for the remote IFD connection.");

		GridLayout remoteLayout = new GridLayout(1, false);
		remoteLayout.marginWidth = 20;
		remoteLayout.marginHeight = 0;
		remoteLayout.verticalSpacing = 6;
		remoteOptionsComposite.setLayout(remoteLayout);

		buttonBasicReaderRemoteIFD = new Button(remoteOptionsComposite, SWT.RADIO);
		buttonBasicReaderRemoteIFD.setText(BASIC_READER);
		buttonBasicReaderRemoteIFD.setToolTipText("Use the basic reader.");

		buttonStandardReaderRemoteIFD = new Button(remoteOptionsComposite, SWT.RADIO);
		buttonStandardReaderRemoteIFD.setText(STANDARD_READER);
		buttonStandardReaderRemoteIFD.setToolTipText("Use the standard reader.");

		remoteReaderTypeHint = ValidatedInput.createMessageLabel(remoteOptionsComposite, 0, 1);

		buttonVSmartcard = new Button(leftComposite, SWT.RADIO);
		buttonVSmartcard.setText(VSMARTCARD);
		buttonVSmartcard.setToolTipText("Use VSmartcard.");

		buttonCLVerifyA = new Button(leftComposite, SWT.RADIO);
		buttonCLVerifyA.setText(CL_VERIFY_A);
		buttonCLVerifyA.setToolTipText("Use CL Verify A.");
	}

	private void createRightPanel(Composite parent) {
		rightPanel = new Composite(parent, SWT.BORDER);
		// Same geometry as the "Retrieved Data" area on the other two pages: grab the remaining width,
		// with the shared minimum/height as the floor.
		GridData rightData = new GridData(SWT.FILL, SWT.FILL, true, true);
		rightData.minimumWidth = ProcessWizard.RIGHT_AREA_MIN_WIDTH;
		rightData.minimumHeight = ProcessWizard.RIGHT_AREA_MIN_HEIGHT;
		rightPanel.setLayoutData(rightData);
		rightPanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout rightLayout = new GridLayout(1, false);
		rightLayout.marginWidth = 15;
		rightLayout.marginHeight = 15;
		rightPanel.setLayout(rightLayout);
	}

	/**
	 * Which hint a change of the reader calls for: one when the technology stays a Virtual PCSC Driver or a
	 * Remote IFD and the reader type changes between Basic and Standard Reader, and one when the technology
	 * changes between these two, in either direction and whatever the reader type.
	 *
	 * @param commTypeBefore the technology selected before, a {@code PREF_COMM_TYPE_*} value
	 * @param commType       the technology now selected
	 * @param before         the reader type before the selection
	 * @param after          the reader type now selected
	 * @return the hint to show, or {@code null} for none
	 */
	static String readerTypeHint(String commTypeBefore, String commType, PreferenceConstants.ReaderType before,
			PreferenceConstants.ReaderType after) {
		if (!hasReaderTypes(commType) || !hasReaderTypes(commTypeBefore)) {
			return null;
		}
		if (!commType.equals(commTypeBefore)) {
			return READER_TYPE_HINT;
		}
		boolean basicOrStandard = (before == PreferenceConstants.ReaderType.BASIC
				|| before == PreferenceConstants.ReaderType.STANDARD)
				&& (after == PreferenceConstants.ReaderType.BASIC || after == PreferenceConstants.ReaderType.STANDARD);
		return basicOrStandard && before != after ? READER_TYPE_HINT : null;
	}

	/** @return whether the technology offers Basic and Standard Reader: the Virtual PCSC Driver and Remote IFD */
	private static boolean hasReaderTypes(String commType) {
		return PreferenceConstants.PREF_COMM_TYPE_VIRTUAL.equals(commType)
				|| PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET.equals(commType);
	}

	/**
	 * Shows the hint of a reader type change in yellow below the options of its technology, where it stays
	 * until the selection changes again or the simulation was started ({@link #clearReaderTypeHint()}). It
	 * describes steps to take in the application, which takes longer to read than a check result. A radio
	 * button fires twice per change (the one deselected and the one selected). The second event sees no
	 * change and leaves the hint as it is. A technology without reader types (vsmartcard, CL Verify) removes
	 * it.
	 */
	private void showReaderTypeHint(String commTypeBefore, PreferenceConstants.ReaderType before,
			PreferenceConstants.ReaderType after) {
		String commType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
		String hint = readerTypeHint(commTypeBefore, commType, before, after);
		if (hint == null && before == after && java.util.Objects.equals(commTypeBefore, commType)) {
			return;
		}
		boolean virtual = PreferenceConstants.PREF_COMM_TYPE_VIRTUAL.equals(commType);
		ValidatedInput.showMessage(virtualReaderTypeHint, virtual && hint != null ? hint : "", null, State.WARNING);
		ValidatedInput.showMessage(remoteReaderTypeHint, !virtual && hint != null ? hint : "", null, State.WARNING);
		leftComposite.layout(true, true);
		this.layout(true, true);
	}

	/**
	 * Removes the hint about a changed reader. Called once the simulation was started successfully: the hint asks for
	 * exactly that start, so the next visit of this page shows no stale hint.
	 */
	public void clearReaderTypeHint() {
		ValidatedInput.showMessage(virtualReaderTypeHint, "", null);
		ValidatedInput.showMessage(remoteReaderTypeHint, "", null);
		leftComposite.layout(true, true);
		this.layout(true, true);
	}

	private void updateSubOptions() {
		boolean showVirtual = buttonVirtualPCSCDriver.getSelection();
		boolean showRemote = butonRemoteIFD.getSelection();

		GridData virtualData = (GridData) virtualOptionsComposite.getLayoutData();
		virtualData.exclude = !showVirtual;
		virtualOptionsComposite.setVisible(showVirtual);

		GridData remoteData = (GridData) remoteOptionsComposite.getLayoutData();
		remoteData.exclude = !showRemote;
		remoteOptionsComposite.setVisible(showRemote);

		leftComposite.layout(true, true);
		this.layout(true, true);
	}

	private void updateRightPanel() {
		ConfigVSmartcardComposite vSmartcardComposite;
		ConfigCLVerifyAComposite clVerifyAComposite;
		if (remoteIfdComposite != null && !remoteIfdComposite.isDisposed()) {
			remoteIfdComposite.disposePairing();
		}

		for (Control child : rightPanel.getChildren()) {
			child.dispose();
		}

		remoteIfdComposite = null;
		activeConfiguration = null;

		if (buttonVirtualPCSCDriver.getSelection()) {
			// Nothing to configure, but the native driver's availability can be checked in advance.
			ConfigVirtualDriverComposite virtualDriverComposite = new ConfigVirtualDriverComposite(rightPanel,
					SWT.NONE);
			virtualDriverComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			activeConfiguration = virtualDriverComposite;
		} else if (butonRemoteIFD.getSelection()) {
			remoteIfdComposite = new ConfigRemoteIfdComposite(rightPanel, SWT.NONE, wizard.getReaderPart());
			remoteIfdComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			activeConfiguration = remoteIfdComposite;
		} else if (buttonVSmartcard.getSelection()) {
			vSmartcardComposite = new ConfigVSmartcardComposite(rightPanel, SWT.NONE);
			vSmartcardComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			activeConfiguration = vSmartcardComposite;
		} else if (buttonCLVerifyA.getSelection()) {
			clVerifyAComposite = new ConfigCLVerifyAComposite(rightPanel, SWT.NONE, true);
			clVerifyAComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			activeConfiguration = clVerifyAComposite;
		}

		if (activeConfiguration != null) {
			activeConfiguration.setValidationListener(this::reportConfigurationValidity);
		}
		// Every fresh verdict of the shown technology reaches the flow bar: pressing "Check" and a change
		// of state (a device paired, a certificate deleted) clear a mark whose cause is gone, and set one
		// when a check starts failing.
		if (activeConfiguration instanceof CheckableTechnology checkable) {
			checkable.setCheckResultListener(ready -> wizard.setTechnologyCheckFailed(!ready));
		}
		reportConfigurationValidity();

		// The freshly built widgets are styled by the SWT.Skin hook (see ThemeApplier.installDialogStyling),
		// so this panel needs no styling pass of its own.
		rightPanel.layout(true, true);
		this.layout(true, true);
	}

	/**
	 * Runs the checks of the currently shown technology configuration (what its "Check" button does),
	 * synchronously, so the wizard can decide before it starts anything. A technology without checks,
	 * or no selection, counts as fine.
	 *
	 * @param keepMessagesOnFailure whether failed results stay visible and do not disappear after a
	 *                              few seconds. Used when the user was sent to this page because of them
	 * @return {@code true} if nothing was found that prevents the simulation from running
	 */
	public boolean runTechnologyChecks(boolean keepMessagesOnFailure) {
		if (activeConfiguration instanceof CheckableTechnology checkable) {
			return checkable.checkTechnology(keepMessagesOnFailure);
		}
		return true;
	}

	/**
	 * Forwards the check state of the shown configuration to the wizard, which blocks starting the
	 * simulation and marks the technology step of the flow bar while a value of the selected
	 * technology is invalid. A technology without validated fields (e.g. the Virtual PCSC Driver)
	 * always counts as valid.
	 */
	private void reportConfigurationValidity() {
		wizard.setTechnologyConfigState(
				activeConfiguration == null ? State.OK : activeConfiguration.getConfigurationState());
	}

	private void updateWizardTechnology(boolean haveToUpdatePrefs) {
		String tech = null;
		String prefCommType = null;
		String prefReaderType = null;
		if (buttonVirtualPCSCDriver.getSelection()) {
			tech = getReaderType(virtualOptionsComposite);
			if (tech == null) {
				buttonBasicReaderVirtual.setSelection(true);
				tech = BASIC_READER;
			}
			if (BASIC_READER.equals(tech))
				prefReaderType = PreferenceConstants.ReaderType.BASIC.name();
			else if (STANDARD_READER.equals(tech))
				prefReaderType = PreferenceConstants.ReaderType.STANDARD.name();
			tech = VIRTUAL_PCSC_DRIVER + " - " + tech;
			prefCommType = PreferenceConstants.PREF_COMM_TYPE_VIRTUAL;
		} else if (butonRemoteIFD.getSelection()) {
			tech = getReaderType(remoteOptionsComposite);
			if (tech == null) {
				buttonBasicReaderRemoteIFD.setSelection(true);
				tech = BASIC_READER;
			}
			if (BASIC_READER.equals(tech))
				prefReaderType = PreferenceConstants.ReaderType.BASIC.name();
			else if (STANDARD_READER.equals(tech))
				prefReaderType = PreferenceConstants.ReaderType.STANDARD.name();
			tech = REMOTE_IFD + " - " + tech;
			prefCommType = PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET;
		} else if (buttonVSmartcard.getSelection()) {
			tech = VSMARTCARD;
			prefCommType = PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD;
			prefReaderType = PreferenceConstants.ReaderType.EXTERNAL.name();
		} else if (buttonCLVerifyA.getSelection()) {
			tech = CL_VERIFY_A;
			prefCommType = PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA;
			prefReaderType = PreferenceConstants.ReaderType.EXTERNAL.name();
		}

		if (haveToUpdatePrefs)
			updateWizardTechnologyInPrefs(prefCommType, prefReaderType);
		wizard.setTechnologySelection(tech);
	}

	private String getReaderType(Composite optionsComposite) {
		String tech = null;
		for (Control c : optionsComposite.getChildren()) {
			if (c instanceof Button b && b.getSelection()) {
				tech = b.getText();
				break;
			}
		}
		return tech;
	}

	private void updateWizardTechnologyInPrefs(String prefCommType, String prefReaderType) {
		if (prefCommType != null)
			PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_COMM_TYPE, prefCommType);
		if (prefReaderType != null)
			PersoSimPreferenceManager.storePreference(PreferenceConstants.PREF_LAST_READER_TYPE, prefReaderType);
	}

	@Override
	public void dispose() {
		if (remoteIfdComposite != null && !remoteIfdComposite.isDisposed()) {
			remoteIfdComposite.disposePairing();
		}
		super.dispose();
	}
}