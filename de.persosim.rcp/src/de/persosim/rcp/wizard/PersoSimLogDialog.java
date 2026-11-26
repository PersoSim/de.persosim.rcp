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
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.simulator.ui.parts.PersoSimPart;

public class PersoSimLogDialog extends Dialog {

	/** Size used while the application window's size is unknown. */
	private static final Point DEFAULT_SIZE = new Point(1200, 800);

	/** PersoSim icons for the dialog title bar, disposed in {@link #close()}. */
	private static final String[] ICON_PATHS = { "icons/persosim16.png", "icons/persosim32.png",
			"icons/persosim48.png", "icons/persosim64.png", "icons/persosim128.png", "icons/persosim256.png" };

	private final UISynchronize sync;
	/**
	 * The background of the header box / flow bar on the wizard pages, owned by {@code ProcessWizard} and passed
	 * in so the dialog matches the pages. Applied programmatically: the e4 CSS engine does not
	 * style this dialog, so a stylesheet rule would have no effect. Not disposed here, since the dialog does
	 * not own it.
	 */
	private Color panelBackgroundHeaderAndFooter;
	/**
	 * The text colour of the active stylesheet, read here because the CSS engine does not style this dialog: on
	 * a dark panel the default black would be unreadable. Owned by {@code ThemeColors} - never disposed here.
	 */
	private Color textColour;
	/**
	 * The application window. Only used to place the log window over it and to close the log with the
	 * application. It is not the log shell's parent, see {@link #getParentShell()}.
	 */
	private final Shell mainShell;
	private PersoSimPart persoSimLogPart;
	private Image[] shellIcons = new Image[0];

	public PersoSimLogDialog(Shell parentShell, UISynchronize sync, Color panelBackgroundHeaderAndFooter) {
		super(parentShell);
		this.sync = sync;
		this.panelBackgroundHeaderAndFooter = panelBackgroundHeaderAndFooter;
		this.textColour = ThemeColors.color(Display.getCurrent(), ThemeColors.Key.TEXT);
		this.mainShell = parentShell;
		// SHELL_TRIM, not DIALOG_TRIM: as a window of its own the log gets minimize/maximize and
		// its own task-bar entry, so it can be sent behind the main window and raised again.
		setShellStyle(SWT.SHELL_TRIM | SWT.MODELESS);
		setBlockOnOpen(false);
		if (parentShell != null && !parentShell.isDisposed()) {
			// Without a parent shell nobody would dispose the log window when the application closes.
			parentShell.addDisposeListener(e -> close());
		}
	}

	/**
	 * Returns {@code null}: a shell parented to the application window is always kept above
	 * it by the window manager, so the main window could not be brought to the front while the log is
	 * open. An unparented shell is an independent top-level window, which can be raised and lowered
	 * freely. It is still opened over the application window (see {@link #getInitialLocation(Point)})
	 * and closed with it (see the constructor).
	 */
	@Override
	protected Shell getParentShell() {
		return null;
	}

	/** Centres the log window over the application window, as a parented dialog would appear. */
	@Override
	protected Point getInitialLocation(Point initialSize) {
		if (mainShell == null || mainShell.isDisposed()) {
			return super.getInitialLocation(initialSize);
		}
		Rectangle parentBounds = mainShell.getBounds();
		return new Point(parentBounds.x + (parentBounds.width - initialSize.x) / 2,
				parentBounds.y + (parentBounds.height - initialSize.y) / 2);
	}

	@Override
	protected Control createContents(Composite parent) {
		Control contents = super.createContents(parent);
		// After everything exists (including the button bar and the log table with its header row): the
		// stylesheet is applied to the whole dialog, the CSS engine does not reach a JFace dialog. The dialog
		// variant puts the panel colour on the shell, which is the surface this dialog paints anyway.
		ThemeApplier.applyDialogDeferred(getShell());
		return contents;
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
		// The stylesheet, applied by us: the CSS engine does not style a JFace dialog. On the panel colour,
		// so the shell does not fall back to the window's white between here and createContents.
		ThemeApplier.apply(container.getShell(), ThemeColors.Key.PANEL);
		// The part builds its own panel(s) around the log table, which would keep the system grey.
		applyPanelBackgroundDeep(container);
		styleLogTable(container);
		return container;
	}

	/**
	 * Re-colours the whole dialog, used when the system's colour scheme changed while it is open.
	 *
	 * @param colour the new panel colour, owned by the caller
	 */
	public void applyPanelBackground(Color colour) {
		ThemeApplier.applyDialogDeferred(getShell());
		this.panelBackgroundHeaderAndFooter = colour;
		// Do not dispose: the colour belongs to ThemeColors, which keeps it alive until the display is disposed.
		// Disposing it here makes the flow bar's paint listener fail with "Argument not valid", because the wizard
		// holds the same instance.
		textColour = ThemeColors.color(Display.getCurrent(), ThemeColors.Key.TEXT);
		Shell shell = getShell();
		if (shell == null || shell.isDisposed()) {
			return;
		}
		shell.setBackground(colour);
		for (Control child : shell.getChildren()) {
			if (child instanceof Composite composite) {
				applyPanelBackgroundDeep(composite);
				styleLogTable(composite);
			}
		}
		shell.layout(true, true);
	}

	/**
	 * Applies the pages' background to the given composite and to every panel below it, so the whole
	 * dialog looks like a wizard page. Input/action widgets (a text field, a button, the log table
	 * itself) are left alone. The table is coloured by {@link #styleLogTable(Composite)}.
	 *
	 * @param composite the root of the widget tree to colour
	 */
	private void applyPanelBackgroundDeep(Composite composite) {
		if (composite == null || composite.isDisposed()) {
			return;
		}
		applyPanelBackground(composite);
		for (Control child : composite.getChildren()) {
			if (child instanceof Label label) {
				if (panelBackgroundHeaderAndFooter != null && !panelBackgroundHeaderAndFooter.isDisposed()) {
					label.setBackground(panelBackgroundHeaderAndFooter);
				}
				applyTextColour(label);
			} else if (child instanceof Table) {
				continue; // rows and header are styled separately
			} else if (child instanceof Composite nested && !(child instanceof Combo)) {
				applyPanelBackgroundDeep(nested);
			}
		}
	}

	/** Colours the log table's rows/columns and its column header like the wizard pages. */
	private void styleLogTable(Composite container) {
		Table table = findTable(container);
		if (table == null || panelBackgroundHeaderAndFooter == null || panelBackgroundHeaderAndFooter.isDisposed()) {
			return;
		}
		table.setBackground(panelBackgroundHeaderAndFooter);
		// The column header is a step darker than the table, out of its own rule.
		table.setHeaderBackground(ThemeColors.color(table.getDisplay(), ThemeColors.Key.TABLE_HEADER));
		// The header text as well. The entries themselves are painted per log level by PersoSimPart.
		applyTextColour(table);
		if (textColour != null && !textColour.isDisposed()) {
			table.setHeaderForeground(textColour);
		}
		if (table.getParent() != null) {
			table.getParent().setBackground(panelBackgroundHeaderAndFooter);
		}
	}

	/**
	 * @param control the control whose text is written in the stylesheet's text colour
	 */
	private void applyTextColour(Control control) {
		if (textColour != null && !textColour.isDisposed() && control != null && !control.isDisposed()) {
			control.setForeground(textColour);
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

	/**
	 * Opens the log window in the size of the application window, so both cover the same area. This is only
	 * the initial size: the log window stays freely resizable (SHELL_TRIM) and, unlike the main window, gets
	 * no minimum size.
	 */
	@Override
	protected Point getInitialSize() {
		if (mainShell == null || mainShell.isDisposed()) {
			return DEFAULT_SIZE;
		}
		Point mainSize = mainShell.getSize();
		return new Point(mainSize.x, mainSize.y);
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText("PersoSim Log");
		// The shell itself, so no system-grey shows through where a child does not cover it.
		if (panelBackgroundHeaderAndFooter != null && !panelBackgroundHeaderAndFooter.isDisposed()) {
			newShell.setBackground(panelBackgroundHeaderAndFooter);
		}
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
	@SuppressWarnings("java:S1166") // an icon that cannot be loaded is skipped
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