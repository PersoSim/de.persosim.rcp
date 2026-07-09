package de.persosim.rcp.wizard;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;

/**
 * Panel showing the PIN / CAN / PUK values and their retry/reset counters of the currently selected
 * personalization. It is rebuilt via {@link #update(Personalization)} whenever the selected profile
 * changes. With no profile selected the rows show "&lt;not set&gt;".
 * <p>
 * Its header, colours, fonts and styles mirror the {@link EIDPanel} (same e4 CSS classes:
 * {@code headerTable} for the title, {@code fieldHeader} for the labels, {@code fieldValue} for the
 * values, {@code rightPanel} for the backgrounds), so that when both are stacked inside a
 * {@link RetrievedDataPanel} they read as one uniform panel.
 */
public class CredentialPanel extends Composite implements ProfileSectionPanel {

	/** Personalization whose PIN/CAN/PUK values are shown, or {@code null} for none. */
	private Personalization perso;

	/** Holds the credential rows. Rebuilt on {@link #refreshRows()} while the header stays. */
	private Composite rowsComposite;

	/**
	 * @param parent the parent composite
	 * @param style  the SWT style (e.g. {@link SWT#BORDER})
	 */
	public CredentialPanel(Composite parent, int style) {
		super(parent, style);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		layout.verticalSpacing = 0;
		setLayout(layout);

		createHeaderBar();

		rowsComposite = new Composite(this, SWT.NONE);
		rowsComposite.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		rowsComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout rowsLayout = new GridLayout(1, false);
		rowsLayout.marginWidth = 6;
		rowsLayout.marginHeight = 6;
		rowsLayout.verticalSpacing = 10;
		rowsComposite.setLayout(rowsLayout);

		refreshRows();
	}

	/** Fixed title row styled like the {@link EIDPanel} header. */
	private void createHeaderBar() {
		Composite headerBar = new Composite(this, SWT.NONE);
		headerBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		headerBar.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout headerLayout = new GridLayout(1, false);
		headerLayout.marginWidth = 6;
		headerLayout.marginHeight = 6;
		headerBar.setLayout(headerLayout);

		Label header = new Label(headerBar, SWT.NONE);
		header.setText("Credentials");
		header.setToolTipText("PIN / CAN / PUK values and their retry counters of the selected profile");
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");
		header.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
	}

	/**
	 * Sets the personalization to display and rebuilds the PIN/CAN/PUK rows.
	 *
	 * @param perso the personalization, or {@code null} to show empty rows
	 */
	public void update(Personalization perso) {
		this.perso = perso;
		refreshRows();
	}

	/**
	 * (Re)builds the PIN/CAN/PUK rows from {@link #perso}. When no profile is
	 * selected ({@code perso == null}) the rows show "&lt;not set&gt;".
	 */
	private void refreshRows() {
		if (rowsComposite == null || rowsComposite.isDisposed()) {
			return;
		}
		for (var child : rowsComposite.getChildren()) {
			child.dispose();
		}
		if (perso == null) {
			createCredentialRow("PIN:", null, null);
			createCredentialRow("CAN:", null, null);
			createCredentialRow("PUK:", null, null);
		} else {
			createCredentialRow("PIN:",
					PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_PIN),
					PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PIN));
			createCredentialRow("CAN:",
					PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_CAN), null); // CAN has no reset counter
			createCredentialRow("PUK:",
					PersonalizationHelper.getPasswordFromMasterFile(perso, Tr03110.ID_PUK),
					PersonalizationHelper.getRetryCounterFromMasterFile(perso, Tr03110.ID_PUK));
		}
		layout(true, true);
	}

	private void createCredentialRow(String name, String value, Integer retryCount) {
		Composite row = new Composite(rowsComposite, SWT.NONE);
		row.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout rowLayout = new GridLayout(2, false);
		rowLayout.horizontalSpacing = 20;
		rowLayout.marginWidth = 0;
		rowLayout.marginHeight = 0;
		row.setLayout(rowLayout);

		Composite valueBox = new Composite(row, SWT.NONE);
		valueBox.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		valueBox.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout valueLayout = new GridLayout(1, false);
		valueLayout.marginWidth = 0;
		valueLayout.marginHeight = 0;
		valueLayout.verticalSpacing = 4;
		valueBox.setLayout(valueLayout);

		Label valueLabel = new Label(valueBox, SWT.NONE);
		valueLabel.setText(name);
		valueLabel.setToolTipText(name + " value.");
		valueLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");

		Text valueText = new Text(valueBox, SWT.READ_ONLY);
		if (value == null)
			value = "<not set>";
		valueText.setText(value);
		valueText.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		valueText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		valueText.setToolTipText(name + " value: " + value);

		Composite retryBox = new Composite(row, SWT.NONE);
		retryBox.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridData retryBoxData = new GridData(SWT.LEFT, SWT.TOP, false, false);
		retryBoxData.widthHint = 100;
		retryBox.setLayoutData(retryBoxData);

		GridLayout retryLayout = new GridLayout(1, false);
		retryLayout.marginWidth = 0;
		retryLayout.marginHeight = 0;
		retryLayout.verticalSpacing = 4;
		retryBox.setLayout(retryLayout);

		// CAN has no reset counter, so its row shows no retry/reset field. The (empty)
		// column is kept so the CAN value field has the same width as PIN and PUK.
		if (!"CAN:".equals(name)) {
			Label retryLabel = new Label(retryBox, SWT.NONE);
			retryLabel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");

			Text retryText = new Text(retryBox, SWT.READ_ONLY);
			String retries;
			if (retryCount == null)
				retries = "<not set>";
			else
				retries = Integer.toString(retryCount);
			retryText.setText(retries);
			retryText.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
			GridData retryTextData = new GridData(SWT.FILL, SWT.CENTER, true, false);
			retryTextData.widthHint = 60;
			retryText.setLayoutData(retryTextData);
			retryText.setToolTipText("Remaining retries: " + retries);

			if ("PIN:".equals(name)) {
				retryLabel.setText("Retries left:");
				retryLabel.setToolTipText("Number of remaining attempts to reset the PIN retry counter.");
			} else if ("PUK:".equals(name)) {
				retryLabel.setText("Reset Count:");
				retryLabel.setToolTipText("Number of remaining attempts to reset the PIN retry counter.");
			}

			retryLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		}
	}
}
