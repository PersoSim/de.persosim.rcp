package de.persosim.rcp.wizard;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.driver.connector.ui.checkers.ValidatedInput;
import de.persosim.simulator.cardobjects.KeyPairObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedKeyList;
import de.persosim.simulator.perso.export.ProfileHelper;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

/**
 * Section for the two Restricted Identification (RI) key pairs of a profile. The two top toggle
 * buttons switch which key pair is shown. The public and private key are shown as hex dumps in
 * read-only text areas. "Generate new material key" replaces both RI key pairs with freshly
 * generated EC key pairs, and "Persist for &lt;profile class&gt;" writes both key pairs into the profile's
 * JSON overlay. The overlay belongs to the class, so the button names the class.
 * <p>
 * As a {@link ProfileSectionPanel} it takes part in the enclosing {@link RetrievedDataPanel}'s
 * Edit/Done flow: generating is only possible in edit mode, "Cancel"/undo restores the originally
 * loaded key pairs, and "Done" saves them with the profile (the generated keys are already set on
 * the perso's key objects). Framed as an SWT {@link Group} titled "RI Key Pairs".
 */
public class RIKeyPairPanel extends Composite implements ProfileSectionPanel {
	private static final String RIGHT_PANEL = "rightPanel";


	/** Base title of the frame / the key-section labels (a "*" is appended while the key material changed). */
	private static final String RI_TITLE = "RI Key Pairs";
	private static final String PUBLIC_KEY_LABEL = "Public Key:";
	private static final String PRIVATE_KEY_LABEL = "Private Key:";
	private static final String CHANGED_MARKER = " *";

	private Personalization perso;
	private String profileName = "";
	private KeyPairObject key1;
	private KeyPairObject key2;
	/** The key pairs as loaded, used to detect changes and to restore on revert. */
	private KeyPair baselineKey1;
	private KeyPair baselineKey2;
	/** 0 = key pair 1, 1 = key pair 2. */
	private int selectedIndex;
	private boolean editing;
	/** Whether the Generate/Persist actions are offered at all (false on the view-only Simulation page). */
	private boolean actionsAllowed = true;
	/** {@code true} once the key material was regenerated since it was loaded/rebaselined. */
	private boolean dirty;
	/** Notified when the dirty state may have changed (so the container updates its header/scrollbar). */
	private Runnable changeListener;

	private final Group frame;
	private final Button keyButton1;
	private final Button keyButton2;
	private final Text publicKeyText;
	private final Text privateKeyText;
	/** The "Public Key:" / "Private Key:" section labels (get a "*" while the key material changed). */
	private Label publicKeyLabel;
	private Label privateKeyLabel;
	private final Composite actionRow;
	private final Button generateButton;
	private final Button persistButton;

	public RIKeyPairPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);

		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		frame = new Group(this, SWT.NONE);
		frame.setText(RI_TITLE);
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "riTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		GridLayout frameLayout = new GridLayout(1, false);
		frameLayout.marginWidth = 6;
		frameLayout.marginHeight = 6;
		frameLayout.verticalSpacing = 8;
		frame.setLayout(frameLayout);

		// Top row: the two RI-key-pair toggle buttons.
		Composite selectorRow = new Composite(frame, SWT.NONE);
		selectorRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		selectorRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout selectorLayout = new GridLayout(2, false);
		selectorLayout.marginWidth = 0;
		selectorLayout.marginHeight = 0;
		selectorLayout.horizontalSpacing = 10;
		selectorRow.setLayout(selectorLayout);

		keyButton1 = new Button(selectorRow, SWT.TOGGLE);
		keyButton1.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
		keyButton1.addListener(SWT.Selection, e -> selectKey(0));

		keyButton2 = new Button(selectorRow, SWT.TOGGLE);
		keyButton2.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
		keyButton2.addListener(SWT.Selection, e -> selectKey(1));

		publicKeyText = createKeySection(PUBLIC_KEY_LABEL, lbl -> publicKeyLabel = lbl);
		privateKeyText = createKeySection(PRIVATE_KEY_LABEL, lbl -> privateKeyLabel = lbl);

		// Bottom row: Generate and Persist, both grouped at the right edge with the same spacing as the
		// two toggle buttons above.
		actionRow = new Composite(frame, SWT.NONE);
		actionRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, RIGHT_PANEL);
		actionRow.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));
		GridLayout actionLayout = new GridLayout(2, false);
		actionLayout.marginWidth = 0;
		actionLayout.marginHeight = 0;
		actionLayout.horizontalSpacing = 10;
		actionRow.setLayout(actionLayout);

		generateButton = new Button(actionRow, SWT.PUSH);
		generateButton.setText("Generate new key material");
		generateButton.setToolTipText("Generate fresh EC key pairs for both RI key pairs");
		// Grab the free space in this cell but sit at its right edge, right next to "Persist".
		generateButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
		generateButton.addListener(SWT.Selection, e -> onGenerate());

		persistButton = new Button(actionRow, SWT.PUSH);
		persistButton.setText("Persist");
		persistButton.setToolTipText("Save both RI key pairs into the profile's overlay");
		persistButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		persistButton.addListener(SWT.Selection, e -> onPersist());

		update(null);
		setEditing(false);
	}

	/** Creates a labelled read-only, monospaced hex-dump text area inside the frame and returns the text. */
	private Text createKeySection(String label, Consumer<Label> labelSink) {
		Label header = new Label(frame, SWT.NONE);
		header.setText(label);
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		header.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
		labelSink.accept(header);

		Text text = new Text(frame, SWT.MULTI | SWT.BORDER | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
		text.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		text.setFont(JFaceResources.getTextFont()); // monospaced: keeps the hex-dump columns aligned
		// A key dump is never typed in: it carries the read-only surface like every other such field.
		ValidatedInput.applyFieldColours(text, false);
		GridData data = new GridData(SWT.FILL, SWT.FILL, true, true);
		data.heightHint = 70;
		text.setLayoutData(data);
		return text;
	}

	/**
	 * Registers a callback invoked when the dirty state may have changed, so the enclosing
	 * {@link RetrievedDataPanel} can refresh its header marker and scrollbar.
	 */
	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	/**
	 * Sets whether the "Generate new key material" / "Persist" action row is offered at all. It is
	 * turned off on the view-only Simulation page, where those actions make no sense.
	 *
	 * @param visible {@code true} to offer the actions, {@code false} to hide them
	 */
	public void setActionsVisible(boolean visible) {
		this.actionsAllowed = visible;
		updateActionRowVisibility();
	}

	/** Shows the Generate/Persist actions where they are allowed (Profile Selection) and editing is possible. */
	private void updateActionRowVisibility() {
		boolean visible = actionsAllowed && editing;
		actionRow.setVisible(visible);
		Object layoutData = actionRow.getLayoutData();
		if (layoutData instanceof GridData) {
			((GridData) layoutData).exclude = !visible;
		}
		frame.layout(true, true);
	}

	/**
	 * Sets the profile file's name, used in the messages of the persist action. What the button shows is the
	 * profile's id, see {@link #updatePersistButtonText()}.
	 *
	 * @param name the profile name, or {@code null}
	 */
	public void setProfileName(String name) {
		this.profileName = name == null ? "" : name;
		updatePersistButtonText();
	}

	/**
	 * Names the profile on the button by its id, not by the file it was loaded from: "Persist for
	 * eAT_01". That is what the overlay the button writes is named after ({@code ProfileId}), and it is how
	 * the rest of the application names a loaded profile. The dialog afterwards shows the written path
	 * itself. Without a loaded profile the button is simply "Persist".
	 */
	private void updatePersistButtonText() {
		String profileId = profileId();
		persistButton.setText(profileId == null ? "Persist" : "Persist for " + profileId);
	}

	/**
	 * @return the id of the loaded profile, or {@code null} while none is loaded. Not to be confused
	 *         with the field {@code profileName}, which is the name of the file it came from
	 */
	private String profileId() {
		return RetrievedDataPanel.profileNameOf(perso);
	}

	@Override
	@SuppressWarnings("java:S1166") // a profile without RI key pairs shows none
	public void update(Personalization perso) {
		this.perso = perso;
		// The button names the class of the loaded profile, which only becomes known here.
		updatePersistButtonText();
		key1 = null;
		key2 = null;
		if (perso != null) {
			try {
				MasterFile mf = PersonalizationHelper.getMasterFile(perso);
				key1 = ProfileHelper.findRiKeyPairObject(mf, OrderedKeyList.ID_RI_1_SPERRMERKMAL);
				key2 = ProfileHelper.findRiKeyPairObject(mf, OrderedKeyList.ID_RI_2_PSEUDONYM);
			} catch (RuntimeException e) {
				key1 = null;
				key2 = null;
			}
		}
		baselineKey1 = key1 == null ? null : key1.getKeyPair();
		baselineKey2 = key2 == null ? null : key2.getKeyPair();
		dirty = false;
		updateChangeMarkers();
		keyButton1.setText("RI Key Pair (keyId" + OrderedKeyList.ID_RI_1_SPERRMERKMAL + ")");
		keyButton2.setText("RI Key Pair (keyId" + OrderedKeyList.ID_RI_2_PSEUDONYM + ")");
		selectKey(0);
		updateEnablement();
	}

	@Override
	public void setEditing(boolean editing) {
		this.editing = editing;
		updateActionRowVisibility();
		updateEnablement();
	}

	@Override
	public boolean isDirty() {
		return dirty;
	}

	@Override
	public boolean validate() {
		return true; // generated EC key pairs are always valid
	}

	@Override
	@SuppressWarnings("java:S1166") // the current key material stays when it cannot be restored
	public void revertChanges() {
		try {
			if (key1 != null && baselineKey1 != null) {
				key1.setKeyPair(baselineKey1);
			}
			if (key2 != null && baselineKey2 != null) {
				key2.setKeyPair(baselineKey2);
			}
		} catch (AccessDeniedException e) {
			// leave the current key material if it cannot be restored
		}
		dirty = false;
		updateChangeMarkers();
		refreshDisplay();
	}

	@Override
	public void revertInvalidFields() {
		// nothing can be invalid here
	}

	@Override
	public List<String> applyChangesToPerso() {
		// The generated key pairs are already set on the perso's key objects, so there is nothing to write here.
		return Collections.emptyList();
	}

	@Override
	public void rebaseline() {
		baselineKey1 = key1 == null ? null : key1.getKeyPair();
		baselineKey2 = key2 == null ? null : key2.getKeyPair();
		dirty = false;
		updateChangeMarkers();
	}

	/**
	 * Reflects the dirty state analogous to the {@link EIDPanel}: while the key material was
	 * regenerated, a "*" is appended to the "Public Key:" / "Private Key:" section labels and to the
	 * "RI Key Pairs" group title.
	 */
	private void updateChangeMarkers() {
		String marker = dirty ? CHANGED_MARKER : "";
		if (frame != null && !frame.isDisposed()) {
			frame.setText(RI_TITLE + marker);
		}
		if (publicKeyLabel != null && !publicKeyLabel.isDisposed()) {
			publicKeyLabel.setText(PUBLIC_KEY_LABEL + marker);
		}
		if (privateKeyLabel != null && !privateKeyLabel.isDisposed()) {
			privateKeyLabel.setText(PRIVATE_KEY_LABEL + marker);
		}
	}

	private void selectKey(int index) {
		selectedIndex = index;
		keyButton1.setSelection(index == 0);
		keyButton2.setSelection(index == 1);
		refreshDisplay();
	}

	private KeyPairObject selectedKey() {
		return selectedIndex == 0 ? key1 : key2;
	}

	private void refreshDisplay() {
		KeyPairObject key = selectedKey();
		if (key == null || key.getKeyPair() == null) {
			publicKeyText.setText("");
			privateKeyText.setText("");
			return;
		}
		publicKeyText.setText(ProfileHelper.getDumpPublicKey(key));
		privateKeyText.setText(ProfileHelper.getDumpPrivateKey(key));
	}

	private void updateEnablement() {
		keyButton1.setEnabled(key1 != null);
		keyButton2.setEnabled(key2 != null);
		boolean canEdit = editing && perso != null && (key1 != null || key2 != null);
		generateButton.setEnabled(canEdit);
		persistButton.setEnabled(canEdit);
	}

	/** Generates fresh EC key material for both RI key pairs. */
	private void onGenerate() {
		try {
			if (key1 != null) {
				key1.setKeyPair(ProfileHelper.generateNewECKeyPair());
			}
			if (key2 != null) {
				key2.setKeyPair(ProfileHelper.generateNewECKeyPair());
			}
		} catch (AccessDeniedException | GeneralSecurityException e) {
			BasicLogger.logException(RIKeyPairPanel.class, "Key generation failed", e, LogLevel.ERROR);
			ThemedMessageDialog.openError(getShell(), "Key generation failed",
					"Could not generate new key pairs:\n" + e.getMessage());
			return;
		}
		dirty = true;
		updateChangeMarkers();
		refreshDisplay();
		notifyChange();
	}

	private void onPersist() {
		if (perso == null) {
			return;
		}
		String name = RetrievedDataPanel.profileLabel(profileId(), profileName);
		name = name.isEmpty() ? "the profile" : "'" + name + "'";
		String overlayPath = ProfileHelper.persistOverlayProfileForPerso(perso);
		if (overlayPath != null) {
			ThemedMessageDialog.openInformation(getShell(), "Key pairs persisted",
					"The RI key pairs of " + name + " were saved to the overlay file:\n\n" + overlayPath);
		} else {
			ThemedMessageDialog.openError(getShell(), "Persist failed",
					"Could not save the RI key pairs to the overlay of " + name + ".");
		}
	}

	private void notifyChange() {
		if (changeListener != null) {
			changeListener.run();
		}
	}
}
