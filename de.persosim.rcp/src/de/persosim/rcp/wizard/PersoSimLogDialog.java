package de.persosim.rcp.wizard;

import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import de.persosim.simulator.ui.parts.PersoSimPart;

public class PersoSimLogDialog extends Dialog {

	/** PersoSim icons for the dialog title bar, disposed in {@link #close()}. */
	private static final String[] ICON_PATHS = { "icons/persosim16.png", "icons/persosim32.png", "icons/persosim48.png" };

	private final UISynchronize sync;
	private PersoSimPart persoSimLogPart;
	private Image[] shellIcons = new Image[0];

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
		shellIcons = loadShellIcons(newShell);
		if (shellIcons.length > 0) {
			newShell.setImages(shellIcons);
		}
	}

	/** Loads the PersoSim title-bar icons from the bundle. The OS picks the best-matching size. */
	private Image[] loadShellIcons(Shell shell) {
		List<Image> images = new ArrayList<>();
		Bundle bundle = FrameworkUtil.getBundle(PersoSimLogDialog.class);
		if (bundle != null) {
			for (String path : ICON_PATHS) {
				URL url = bundle.getEntry(path);
				if (url == null) {
					continue;
				}
				try (InputStream in = url.openStream()) {
					images.add(new Image(shell.getDisplay(), in));
				} catch (Exception e) {
					// skip an icon that cannot be loaded
				}
			}
		}
		return images.toArray(new Image[0]);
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
		for (Image icon : shellIcons) {
			if (icon != null && !icon.isDisposed()) {
				icon.dispose();
			}
		}
		shellIcons = new Image[0];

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