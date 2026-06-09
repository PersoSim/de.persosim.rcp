package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;

import de.persosim.simulator.ui.parts.PersoSimPart;

public class PersoSimLogDialog extends Dialog {

	private final UISynchronize sync;
	private PersoSimPart persoSimLogPart;

	public PersoSimLogDialog(Shell parentShell, UISynchronize sync) {
		super(parentShell);
		this.sync = sync;
		setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MODELESS);
		setBlockOnOpen(false);
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite container = (Composite) super.createDialogArea(parent);
		container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		persoSimLogPart = new PersoSimPart(sync);
		persoSimLogPart.createComposite(container);
		return container;
	}

	@Override
	protected Point getInitialSize() {
		return new Point(1200, 800);
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText("PersoSim Log");
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent) {
		// No buttons
	}

	@Override
	public boolean close() {
		if (persoSimLogPart != null) {
			persoSimLogPart.onDestroy();
			persoSimLogPart = null;
		}

		Shell shell = getShell();
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		return super.close();
	}

	public PersoSimPart getPersoSimLogPart() {
		return persoSimLogPart;
	}
}