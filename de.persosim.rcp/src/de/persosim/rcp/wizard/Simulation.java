package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.utils.PreferencesHelper;
import de.persosim.simulator.preferences.PreferenceConstants;

public class Simulation extends Composite {

	private final ProcessWizard wizard;

	private Composite leftContainer;
	private Composite credentialPanel;
	private Composite autoPasswordPanel;

	private Text pinText;
	private Text pukText;
	private Text canText;

	private Text pinRetriesText;
	private Text pukRetriesText;
	private Text canRetriesText;

	private Text profileSelectedText;
	private Text technologySelectedText;

	private Text autoPasswordText;
	private Button autoPasswordCheckbox;

	public Simulation(Composite parent, int style, ProcessWizard wizard) {
		super(parent, style);
		this.wizard = wizard;

		setLayout(new GridLayout(1, false));

		Composite topComposite = new Composite(this, SWT.NONE);
		topComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		GridLayout topLayout = new GridLayout(2, false);
		topLayout.horizontalSpacing = 40;
		topLayout.marginWidth = 20;
		topLayout.marginHeight = 20;
		topComposite.setLayout(topLayout);

		createLeftSide(topComposite);
	}

	private void createLeftSide(Composite parent) {
		leftContainer = new Composite(parent, SWT.NONE);
		leftContainer.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		GridLayout leftContainerLayout = new GridLayout(2, false);
		leftContainerLayout.marginWidth = 0;
		leftContainerLayout.marginHeight = 0;
		leftContainerLayout.horizontalSpacing = 100;
		leftContainerLayout.verticalSpacing = 0;
		leftContainer.setLayout(leftContainerLayout);

		createAutoPasswordPanel(leftContainer);
		updateAutoPasswordPanelStatus();
		createCredentialPanel(leftContainer);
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

		Label autoPasswordLabel = new Label(autoPasswordPanel, SWT.NONE);
		autoPasswordLabel.setText("Enter Password:");
		autoPasswordLabel.setToolTipText("Enter the appropriate password (PIN, PUK, or CAN) for automatic input.");

		autoPasswordText = new Text(autoPasswordPanel, SWT.BORDER);
		autoPasswordText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		autoPasswordText.setToolTipText("Password value that can be used for automatic input.");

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

		createCredentialRow(credentialPanel, "PIN:", "123456", "3");
		createCredentialRow(credentialPanel, "CAN:", "654321", "1");
		createCredentialRow(credentialPanel, "PUK:", "12345678", "10");
	}

	private void createCredentialRow(Composite parent, String name, String value, String retries) {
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
		retryText.setText(retries);
		GridData retryTextData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		retryTextData.widthHint = 60;
		retryText.setLayoutData(retryTextData);
		retryText.setToolTipText("Remaining retries: " + retries);

		if ("PIN:".equals(name)) {
			retryLabel.setText("Retries:");
			retryLabel.setToolTipText("Number of remaining attempts to reset the PIN retry counter.");
			pinText = valueText;
			pinRetriesText = retryText;
		} else if ("CAN:".equals(name)) {
			retryLabel.setText("Retries:");
			retryLabel.setToolTipText("Number of remaining attempts to reset the CAN retry counter.");
			canText = valueText;
			canRetriesText = retryText;
		} else if ("PUK:".equals(name)) {
			retryLabel.setText("Retry Count:");
			retryLabel.setToolTipText("Number of remaining attempts to decrease the PUK reset counter.");
			pukText = valueText;
			pukRetriesText = retryText;
		}

		retryLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
	}
}