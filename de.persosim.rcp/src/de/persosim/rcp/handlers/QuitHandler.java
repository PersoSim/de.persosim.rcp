package de.persosim.rcp.handlers;

import org.eclipse.e4.core.di.annotations.Execute;
import org.eclipse.e4.ui.workbench.IWorkbench;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;


public class QuitHandler {
	@Execute
	public void execute(IWorkbench workbench, Shell shell){
		if (ThemedMessageDialog.openConfirm(shell, "Confirmation",
				"Do you want to exit?")) {
			workbench.close();
		}
	}
}
