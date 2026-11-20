package de.persosim.rcp.wizard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.spec.InvalidKeySpecException;
import java.util.Collections;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.signing.SecInfoCmsBuilder;
import de.persosim.rcp.signing.SecInfoFileUpdater;
import de.persosim.rcp.signing.SignedSecInfoFileUpdater;
import de.persosim.simulator.cardobjects.CardFile;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.cardobjects.ShortFileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.simulator.protocols.SecInfoPublicity;
import de.persosim.simulator.protocols.ta.CertificateRole;
import de.persosim.simulator.protocols.ta.RelativeAuthorization;
import de.persosim.simulator.protocols.ta.TerminalType;
import de.persosim.simulator.seccondition.OrSecCondition;
import de.persosim.simulator.seccondition.SecCondition;
import de.persosim.simulator.seccondition.TaSecurityCondition;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.BitField;
import de.persosim.simulator.utils.HexString;
import de.persosim.driver.connector.ui.dialogs.PersoSimFileDialog;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

/**
 * Section for (re)generating the signed security files of a profile. The upper area lists the
 * Elementary Files that can be updated (EF.CardAccess / EF.CardSecurity / EF.ChipSecurity). The
 * lower area selects the document signer (DS) certificate and private key files and the signature
 * algorithm. "Update" regenerates the selected EFs on the profile: EF.CardAccess unsigned,
 * EF.CardSecurity / EF.ChipSecurity as a CMS signature over the SecInfos using the DS cert/key/algo.
 * <p>
 * Framed as an SWT {@link Group} titled "Signature Settings". As a {@link ProfileSectionPanel} it is
 * an expert action: it exists only in the Profile Selection instance of the enclosing
 * {@link RetrievedDataPanel} and is shown there only while "Expert Mode" is checked. After an update it
 * reports dirty so "Done" saves the re-signed profile. Its settings
 * persist via {@link PersoSimPreferenceManager}.
 */
public class SignatureSettingsPanel extends Composite implements ProfileSectionPanel {

	private static final String FIELD_VALUE = "fieldValue";
	// Preference keys. Kept as they are, so settings stored by an earlier version are still read.
	private static final String CFG_DSKEY = "DSKEY";
	private static final String CFG_DSCERT = "DSCERT";
	private static final String CFG_DSALGO = "DSALGO";
	private static final String CFG_UPDATE_EF_CARD_ACCESS = "UPDATE_EFCARDACCESS";
	private static final String CFG_UPDATE_EF_CARD_SECURITY = "UPDATE_EFCARDSECURITY";
	private static final String CFG_UPDATE_EF_CHIP_SECURITY = "UPDATE_EFCHIPSECURITY";

	private static final String[] ALGORITHMS = { "SHA256withECDSA", "SHA384withECDSA", "SHA512withECDSA" };

	/** Base title of the frame (a "*" is appended after an update re-signed the security files). */
	private static final String SIGNATURE_TITLE = "Signature Settings";
	/** Marker appended to the group title while the security files were re-signed but not yet saved. */
	private static final String CHANGED_MARKER = " *";

	private static final int FID_CARD_ACCESS = 0x011C;
	private static final int FID_CARD_SECURITY = 0x011D;
	private static final int FID_CHIP_SECURITY = 0x011B;

	private Personalization perso;
	private boolean editing;
	private boolean dirty;
	private Runnable changeListener;

	private final Group frame;
	private final Button cbCardAccess;
	private final Button cbCardSecurity;
	private final Button cbChipSecurity;
	private final Text txtDsCert;
	private final Text txtDsKey;
	private final Button dsCertBrowse;
	private final Button dsKeyBrowse;
	private final Combo algoCombo;
	private final Button updateButton;

	public SignatureSettingsPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText(SIGNATURE_TITLE);
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "signatureTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		layout.verticalSpacing = 8;
		frame.setLayout(layout);

		// Group "Data Groups to be updated".
		Group dgGroup = new Group(frame, SWT.NONE);
		dgGroup.setText("Data Groups to be updated");
		dgGroup.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldTitle");
		dgGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout dgLayout = new GridLayout(1, false);
		dgLayout.marginWidth = 8;
		dgLayout.marginHeight = 8;
		dgGroup.setLayout(dgLayout);

		cbCardAccess = new Button(dgGroup, SWT.CHECK);
		cbCardAccess.setText("EF.CardAccess");
		cbCardAccess.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, FIELD_VALUE);
		cbCardSecurity = new Button(dgGroup, SWT.CHECK);
		cbCardSecurity.setText("EF.CardSecurity");
		cbCardSecurity.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, FIELD_VALUE);
		cbChipSecurity = new Button(dgGroup, SWT.CHECK);
		cbChipSecurity.setText("EF.ChipSecurity");
		cbChipSecurity.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, FIELD_VALUE);

		// Group "DS Certificate".
		Group certGroup = new Group(frame, SWT.NONE);
		certGroup.setText("DS Certificate");
		certGroup.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldTitle");
		certGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout certLayout = new GridLayout(3, false);
		certLayout.marginWidth = 8;
		certLayout.marginHeight = 8;
		certGroup.setLayout(certLayout);

		new Label(certGroup, SWT.NONE).setText("DS Cert:");
		txtDsCert = new Text(certGroup, SWT.BORDER);
		txtDsCert.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		txtDsCert.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, FIELD_VALUE);
		dsCertBrowse = new Button(certGroup, SWT.PUSH);
		dsCertBrowse.setText("Browse");
		dsCertBrowse.addListener(SWT.Selection, e -> browse(txtDsCert, "*.der", "DS certificate files"));

		new Label(certGroup, SWT.NONE).setText("DS Key:");
		txtDsKey = new Text(certGroup, SWT.BORDER);
		txtDsKey.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		txtDsKey.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, FIELD_VALUE);
		dsKeyBrowse = new Button(certGroup, SWT.PUSH);
		dsKeyBrowse.setText("Browse");
		dsKeyBrowse.addListener(SWT.Selection, e -> browse(txtDsKey, "*.pkcs8", "DS key files"));

		Composite algoRow = new Composite(certGroup, SWT.NONE);
		algoRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		algoRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
		GridLayout algoLayout = new GridLayout(2, false);
		algoLayout.marginWidth = 0;
		algoRow.setLayout(algoLayout);
		new Label(algoRow, SWT.NONE).setText("DS Algo:");
		algoCombo = new Combo(algoRow, SWT.DROP_DOWN | SWT.READ_ONLY);
		algoCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		algoCombo.setItems(ALGORITHMS);
		algoCombo.setVisibleItemCount(ALGORITHMS.length);

		updateButton = new Button(frame, SWT.PUSH);
		updateButton.setText("Update signed files");
		updateButton.setToolTipText("Regenerate the selected security files (and sign them with the DS key)");
		// Let the layout size the button to its full label (after the e4 CSS font is applied), like the
		// other buttons. A fixed widthHint computed here would use the pre-CSS font and clip the text.
		updateButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		updateButton.addListener(SWT.Selection, e -> onUpdate());

		loadPreferences();
		update(null);
		setEditing(false);
	}

	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	@Override
	public void update(Personalization perso) {
		this.perso = perso;
		dirty = false;
		updateChangeMarker();
		updateEnablement();
	}

	/** Appends/removes the "*" on the "Signature Settings" group title according to the dirty state. */
	private void updateChangeMarker() {
		if (frame != null && !frame.isDisposed()) {
			frame.setText(dirty ? SIGNATURE_TITLE + CHANGED_MARKER : SIGNATURE_TITLE);
		}
	}

	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		updateEnablement();
	}

	@Override
	public boolean isDirty() {
		return dirty;
	}

	@Override
	public boolean validate() {
		return true;
	}

	@Override
	public void revertChanges() {
		// Re-signing cannot be trivially undone. The regenerated EFs remain on the in-memory perso but
		// are only persisted by "Done". Just clear the dirty flag so the shared header does not linger.
		rebaseline();
	}

	@Override
	public void revertInvalidFields() {
		// nothing to validate
	}

	@Override
	public List<String> applyChangesToPerso() {
		// The regenerated EFs are already set on the perso, so there is nothing to write here.
		return Collections.emptyList();
	}

	@Override
	public void rebaseline() {
		dirty = false;
		updateChangeMarker();
	}

	private void updateEnablement() {
		boolean enabled = editing && perso != null;
		for (Control control : new Control[] { cbCardAccess, cbCardSecurity, cbChipSecurity, txtDsCert, txtDsKey,
				dsCertBrowse, dsKeyBrowse, algoCombo, updateButton }) {
			control.setEnabled(enabled);
		}
	}

	private void browse(Text target, String filterExtension, String filterName) {
		PersoSimFileDialog fileDialog = new PersoSimFileDialog(getShell(), SWT.OPEN);
		fileDialog.setPathMemory(PersoSimFileDialog.MEMORY_DS_FILES);
		fileDialog.setText("Open");
		fileDialog.setFilterExtensions(new String[] { filterExtension, PersoSimFileDialog.ALL_FILES_PATTERN });
		fileDialog.setFilterNames(new String[] { filterName + " (" + filterExtension + ")", PersoSimFileDialog.ALL_FILES_NAME });
		String selection = fileDialog.openDlg();
		if (selection != null) {
			target.setText(selection);
		}
	}

	private void loadPreferences() {
		cbCardAccess.setSelection(Boolean.parseBoolean(PersoSimPreferenceManager.getPreference(CFG_UPDATE_EF_CARD_ACCESS)));
		cbCardSecurity.setSelection(Boolean.parseBoolean(PersoSimPreferenceManager.getPreference(CFG_UPDATE_EF_CARD_SECURITY)));
		cbChipSecurity.setSelection(Boolean.parseBoolean(PersoSimPreferenceManager.getPreference(CFG_UPDATE_EF_CHIP_SECURITY)));
		String cert = PersoSimPreferenceManager.getPreference(CFG_DSCERT);
		if (cert != null) {
			txtDsCert.setText(cert);
		}
		String key = PersoSimPreferenceManager.getPreference(CFG_DSKEY);
		if (key != null) {
			txtDsKey.setText(key);
		}
		String algo = PersoSimPreferenceManager.getPreference(CFG_DSALGO);
		int index = 1; // default SHA384withECDSA
		for (int i = 0; i < ALGORITHMS.length; i++) {
			if (ALGORITHMS[i].equals(algo)) {
				index = i;
				break;
			}
		}
		algoCombo.select(index);
	}

	private void storePreferences() {
		PersoSimPreferenceManager.storePreference(CFG_UPDATE_EF_CARD_ACCESS, Boolean.toString(cbCardAccess.getSelection()));
		PersoSimPreferenceManager.storePreference(CFG_UPDATE_EF_CARD_SECURITY, Boolean.toString(cbCardSecurity.getSelection()));
		PersoSimPreferenceManager.storePreference(CFG_UPDATE_EF_CHIP_SECURITY, Boolean.toString(cbChipSecurity.getSelection()));
		PersoSimPreferenceManager.storePreference(CFG_DSCERT, txtDsCert.getText());
		PersoSimPreferenceManager.storePreference(CFG_DSKEY, txtDsKey.getText());
		PersoSimPreferenceManager.storePreference(CFG_DSALGO, algoCombo.getText());
	}

	private void onUpdate() {
		if (perso == null) {
			return;
		}
		storePreferences();

		boolean updateCardAccess = cbCardAccess.getSelection();
		boolean updateCardSecurity = cbCardSecurity.getSelection();
		boolean updateChipSecurity = cbChipSecurity.getSelection();
		if (!(updateCardAccess || updateCardSecurity || updateChipSecurity)) {
			ThemedMessageDialog.openInformation(getShell(), "Info",
					"No files are selected to be updated, please review the signature settings.");
			return;
		}

		String dsCert = txtDsCert.getText();
		String dsKey = txtDsKey.getText();
		String dsAlgo = algoCombo.getText();
		if ((updateCardSecurity || updateChipSecurity) && (dsCert.isBlank() || dsKey.isBlank() || dsAlgo.isBlank())) {
			ThemedMessageDialog.openError(getShell(), "Error on document signer certificates",
					"Please check the document signer certificate settings.");
			return;
		}

		MasterFile mf = PersonalizationHelper.getMasterFile(perso);

		if (updateCardAccess) {
			ensureEfCardAccess(mf);
			new SecInfoFileUpdater(null, new FileIdentifier(FID_CARD_ACCESS), SecInfoPublicity.PUBLIC).execute(perso);
		}
		// The publicity level of a file has to match the condition under which it may be read, as built by
		// ensureEfCardSecurity/ensureEfChipSecurity below and by AbstractProfile for every shipped profile:
		// EF.CardSecurity is readable after ANY Terminal Authentication and therefore gets the AUTHENTICATED
		// set, while EF.ChipSecurity is reserved for an IS or an AT holding the privileged bit and therefore
		// gets the PRIVILEGED one. This also puts the EIDSecurityInfo with the hashes of the eID data groups
		// into EF.ChipSecurity only: NpaProtocol emits it at PRIVILEGED, and TR-03110 has it in that file
		// alone, because hashes over data groups with little entropy (date of birth, community id) can be
		// brute-forced and must not be open to every authenticated terminal.
		// Do not swap these two levels: the strictly guarded file would then carry the less privileged
		// content, and an ordinary AT could read the privileged CA key and those hashes.
		try {
			if (updateCardSecurity) {
				ensureEfCardSecurity(mf);
				SecInfoCmsBuilder builder = new SecInfoCmsBuilder(Files.readAllBytes(Paths.get(dsCert)),
						Files.readAllBytes(Paths.get(dsKey)), dsAlgo);
				new SignedSecInfoFileUpdater(null, new FileIdentifier(FID_CARD_SECURITY), SecInfoPublicity.AUTHENTICATED, builder)
						.execute(perso);
			}
			if (updateChipSecurity) {
				ensureEfChipSecurity(mf);
				SecInfoCmsBuilder builder = new SecInfoCmsBuilder(Files.readAllBytes(Paths.get(dsCert)),
						Files.readAllBytes(Paths.get(dsKey)), dsAlgo);
				new SignedSecInfoFileUpdater(null, new FileIdentifier(FID_CHIP_SECURITY), SecInfoPublicity.PRIVILEGED, builder)
						.execute(perso);
			}
		} catch (InvalidKeySpecException | IOException e) {
			BasicLogger.logException(SignatureSettingsPanel.class, "Reading the document signer certificates failed", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), "Error on reading document signer certificates",
					"Please check the document signer certificate settings:\n" + e.getMessage());
			return;
		}

		dirty = true;
		updateChangeMarker();
		notifyChange();
		ThemedMessageDialog.openInformation(getShell(), "Signatures updated",
				"The selected security files were regenerated. Use \"Done\" to save the profile.");
	}

	@SuppressWarnings("java:S1166") // the updater reports the error
	private void ensureEfCardAccess(MasterFile mf) {
		if (!mf.findChildren(new FileIdentifier(FID_CARD_ACCESS)).isEmpty()) {
			return;
		}
		try {
			TlvDataObject tlv = TlvDataObjectFactory.createTLVDataObject(HexString.toByteArray("3000"));
			CardFile ef = new ElementaryFile(new FileIdentifier(FID_CARD_ACCESS), new ShortFileIdentifier(0x1C),
					tlv.toByteArray(), SecCondition.ALLOWED, SecCondition.DENIED, SecCondition.DENIED);
			mf.addChild(ef);
		} catch (AccessDeniedException e) {
			// leave it to the updater to report an error
		}
	}

	@SuppressWarnings("java:S1166") // the updater reports the error
	private void ensureEfCardSecurity(MasterFile mf) {
		if (!mf.findChildren(new FileIdentifier(FID_CARD_SECURITY)).isEmpty()) {
			return;
		}
		try {
			CardFile ef = new ElementaryFile(new FileIdentifier(FID_CARD_SECURITY), new ShortFileIdentifier(0x1D),
					HexString.toByteArray("3100"), new TaSecurityCondition(), SecCondition.DENIED, SecCondition.DENIED);
			mf.addChild(ef);
		} catch (AccessDeniedException e) {
			// leave it to the updater to report an error
		}
	}

	@SuppressWarnings("java:S1166") // the updater reports the error
	private void ensureEfChipSecurity(MasterFile mf) {
		if (!mf.findChildren(new FileIdentifier(FID_CHIP_SECURITY)).isEmpty()) {
			return;
		}
		try {
			SecCondition taWithIs = new TaSecurityCondition(TerminalType.IS, null);
			SecCondition taWithAtPrivileged = new TaSecurityCondition(TerminalType.AT,
					new RelativeAuthorization(CertificateRole.TERMINAL, new BitField(38).flipBit(3)));
			CardFile ef = new ElementaryFile(new FileIdentifier(FID_CHIP_SECURITY), new ShortFileIdentifier(0x1B),
					HexString.toByteArray("3100"), new OrSecCondition(taWithIs, taWithAtPrivileged), SecCondition.DENIED,
					SecCondition.DENIED);
			mf.addChild(ef);
		} catch (AccessDeniedException e) {
			// leave it to the updater to report an error
		}
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
	}
}
