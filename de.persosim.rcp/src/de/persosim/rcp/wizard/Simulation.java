package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

public class Simulation extends Composite {

	private final ProcessWizard wizard;

	private Composite leftContainer;
	private Composite credentialPanel;
	private Composite autoPinPanel;

	private Text pinText;
	private Text pukText;
	private Text canText;

	private Text pinRetriesText;
	private Text pukRetriesText;
	private Text canRetriesText;

	private Text profileSelectedText;
	private Text technologySelectedText;

	private Text autoPinText;
	private Button autoPinCheckbox;

	public Simulation(Composite parent, int style, UISynchronize sync, ProcessWizard wizard) {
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

	    createAutoPinPanel(leftContainer);
	    createCredentialPanel(leftContainer);
	}

	private void createAutoPinPanel(Composite parent) {
		autoPinPanel = new Composite(parent, SWT.BORDER);
	    GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
	    data.widthHint = 320;
		autoPinPanel.setLayoutData(data);
		autoPinPanel.setLayout(new GridLayout(1, false));
		autoPinPanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 15;
		layout.marginHeight = 15;
		layout.verticalSpacing = 10;
		autoPinPanel.setLayout(layout);

		Label autoPinLabel = new Label(autoPinPanel, SWT.NONE);
		autoPinLabel.setText("Enter PIN:");

		autoPinText = new Text(autoPinPanel, SWT.BORDER);
		autoPinText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		autoPinCheckbox = new Button(autoPinPanel, SWT.CHECK);
		autoPinCheckbox.setText("automatic input");
	}

	private void createCredentialPanel(Composite parent) {
	    credentialPanel = new Composite(parent, SWT.BORDER);
	    GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
	    data.widthHint = 320;
	    credentialPanel.setLayoutData(data);
	    credentialPanel.setLayout(new GridLayout(1, false));
		credentialPanel.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "leftPanel");

		GridLayout layout = new GridLayout(1, false);
		layout.verticalSpacing = 20;
		layout.marginWidth = 15;
		layout.marginHeight = 15;
		credentialPanel.setLayout(layout);

		createCredentialRow(credentialPanel, "PIN:", "123456", "3");
		createCredentialRow(credentialPanel, "PUK:", "12345678", "10");
		createCredentialRow(credentialPanel, "CAN:", "654321", "1");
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

		Text valueText = new Text(valueBox, SWT.BORDER | SWT.READ_ONLY);
		valueText.setText(value);
		valueText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

		Composite retryBox = new Composite(row, SWT.NONE);
		retryBox.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

		GridLayout retryLayout = new GridLayout(1, false);
		retryLayout.marginWidth = 0;
		retryLayout.marginHeight = 0;
		retryLayout.verticalSpacing = 4;
		retryBox.setLayout(retryLayout);

		Label retryLabel = new Label(retryBox, SWT.NONE);
		retryLabel.setText("Retries:");

		Text retryText = new Text(retryBox, SWT.BORDER | SWT.READ_ONLY);
		retryText.setText(retries);
		retryText.setLayoutData(new GridData(60, SWT.CENTER, false, false));

		if ("PIN:".equals(name)) {
			pinText = valueText;
			pinRetriesText = retryText;
		} else if ("PUK:".equals(name)) {
			pukText = valueText;
			pukRetriesText = retryText;
		} else if ("CAN:".equals(name)) {
			canText = valueText;
			canRetriesText = retryText;
		}
	}


}