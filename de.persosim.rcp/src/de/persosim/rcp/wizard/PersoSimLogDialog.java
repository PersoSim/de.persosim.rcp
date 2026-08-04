package de.persosim.rcp.wizard;

import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import de.persosim.simulator.ui.parts.PersoSimPart;

public class PersoSimLogDialog extends Dialog {

	/** PersoSim icons for the dialog title bar, disposed in {@link #close()}. */
	private static final String[] ICON_PATHS = { "icons/persosim16.png", "icons/persosim32.png", "icons/persosim48.png" };

	private final UISynchronize sync;
	/**
	 * The background of the header box / flow bar on the wizard pages, owned by {@code ProcessWizard} and passed
	 * in so the dialog matches the pages. Applied programmatically: the e4 CSS engine does not
	 * style this dialog, so a stylesheet rule would have no effect. Not disposed here, since the dialog does
	 * not own it.
	 */
	private final Color panelBackgroundHeaderAndFooter;
	private PersoSimPart persoSimLogPart;
	private Image[] shellIcons = new Image[0];

	public PersoSimLogDialog(Shell parentShell, UISynchronize sync, Color panelBackgroundHeaderAndFooter) {
		super(parentShell);
		this.sync = sync;
		this.panelBackgroundHeaderAndFooter = panelBackgroundHeaderAndFooter;
		setShellStyle(SWT.DIALOG_TRIM | SWT.RESIZE | SWT.MODELESS);
		setBlockOnOpen(false);
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite container = (Composite) super.createDialogArea(parent);
		container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		// Set before the part is created: it copies this background onto the log table and its header.
		applyPanelBackground(parent);
		applyPanelBackground(container);
		persoSimLogPart = new PersoSimPart(sync);
		persoSimLogPart.createComposite(container);
		styleLogTable(container);
		return container;
	}

	/** Colours the log table's rows/columns and its column header like the wizard pages. */
	private void styleLogTable(Composite container) {
		Table table = findTable(container);
		if (table == null || panelBackgroundHeaderAndFooter == null || panelBackgroundHeaderAndFooter.isDisposed()) {
			return;
		}
		table.setBackground(panelBackgroundHeaderAndFooter);
		table.setHeaderBackground(panelBackgroundHeaderAndFooter);
		if (table.getParent() != null) {
			table.getParent().setBackground(panelBackgroundHeaderAndFooter);
		}
	}

	/** Applies the pages' background colour to the given composite (no-op without a usable colour). */
	private void applyPanelBackground(Composite composite) {
		if (composite != null && !composite.isDisposed() && panelBackgroundHeaderAndFooter != null && !panelBackgroundHeaderAndFooter.isDisposed()) {
			composite.setBackground(panelBackgroundHeaderAndFooter);
		}
	}

	/** @return the first {@link Table} in the widget tree below {@code parent}, or {@code null}. */
	private static Table findTable(Composite parent) {
		for (Control child : parent.getChildren()) {
			if (child instanceof Table table) {
				return table;
			}
			if (child instanceof Composite composite) {
				Table nested = findTable(composite);
				if (nested != null) {
					return nested;
				}
			}
		}
		return null;
	}

	@Override
	protected Point getInitialSize() {
		return new Point(1200, 800);
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText("PersoSim Log");
		// Set before the contents are created: every child control (and the fonts PersoSimPart derives from
		// them) then inherits the pages' typeface, since the CSS engine does not style this dialog.
		Font pageFont = FontManager.getFont();
		if (pageFont != null && !pageFont.isDisposed()) {
			newShell.setFont(pageFont);
		}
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
	protected Control createButtonBar(Composite parent) {
		// The bar stays empty, but JFace still creates it. Colour it too, so no system-grey strip shows.
		Control buttonBar = super.createButtonBar(parent);
		if (buttonBar instanceof Composite composite) {
			applyPanelBackground(composite);
		}
		return buttonBar;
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