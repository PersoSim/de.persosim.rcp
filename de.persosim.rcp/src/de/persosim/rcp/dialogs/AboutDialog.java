package de.persosim.rcp.dialogs;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

import org.eclipse.core.runtime.IProduct;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageDataProvider;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.osgi.framework.Bundle;
import org.osgi.framework.Version;
import org.eclipse.swt.widgets.Button;
import org.eclipse.jface.dialogs.IDialogConstants;

import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.rcp.utils.RcpUtils;
import de.persosim.rcp.wizard.FontManager;
import jakarta.inject.Inject;

public class AboutDialog extends Dialog {

	public static final String PERSOSIM_URL = "http://www.persosim.de";
	/** Logo shown on top of the dialog. The bundle ships a PNG of exactly this size. */
	private static final int LOGO_SIZE = 128;
	/** The size used on a HiDPI/Retina display (zoom 200), also shipped as a PNG. */
	private static final int LOGO_SIZE_HIGH_DPI = 2 * LOGO_SIZE;

	private Image image = null;

	@Inject
	public AboutDialog(Shell parentShell) {
		super(parentShell);

		// One image per zoom level, not a single fixed-size PNG: the platform asks for the size it
		// needs (128 px normally, 256 px on a HiDPI/Retina display), so the logo stays crisp everywhere
		// and is not scaled up by the toolkit.
		image = new Image(Display.getDefault(),
				(ImageDataProvider) zoom -> logoData(zoom >= 200 ? LOGO_SIZE_HIGH_DPI : LOGO_SIZE));
	}

	/**
	 * @param size the logo's edge length in pixels
	 * @return the image data of that PNG, or {@code null} if the bundle does not ship it
	 */
	private static ImageData logoData(int size) {
		try {
			URL url = new URL("platform:/plugin/de.persosim.rcp/icons/persosim" + size + ".png");
			try (InputStream inputStream = url.openConnection().getInputStream()) {
				return new ImageData(inputStream);
			}
		} catch (IOException | SWTException e) {
			BasicLogger.logException("cannot load the logo of size " + size, e, LogLevel.WARN);
			return null;
		}
	}

	@Override
	public boolean close() {
		if (image != null && !image.isDisposed()) {
			image.dispose();
		}
		return super.close();
	}

	@Override
	protected Control createContents(Composite parent) {
		Control contents = super.createContents(parent);
		// After the buttons exist: the stylesheet is applied to the whole dialog, since the CSS engine does
		// not reach a JFace dialog. The Button rule gives them their blue with black text, like everywhere
		// else. The dialog variant puts the panel colour on the shell, so its composites and labels (none of
		// which the sheet names) sit on the green of a panel, not on the window's white.
		ThemeApplier.applyDialogDeferred(getShell());
		return contents;
	}

	@Override
	protected Control createDialogArea(Composite parentComposite) {
		Composite container = (Composite) super.createDialogArea(parentComposite);
		// One centred column: logo on top, all texts below it.
		GridLayout containerLayout = new GridLayout(1, false);
		containerLayout.marginWidth = 20;
		containerLayout.marginHeight = 15;
		containerLayout.verticalSpacing = 8;
		container.setLayout(containerLayout);

		Label logo = new Label(container, SWT.NONE);
		logo.setImage(image);
		logo.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, true, false));

		// Name and version share one row ("PersoSim <version>"), keeping their different font sizes.
		Composite titleRow = new Composite(container, SWT.NONE);
		titleRow.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, true, false));
		GridLayout titleLayout = new GridLayout(2, false);
		titleLayout.marginWidth = 0;
		titleLayout.marginHeight = 0;
		titleLayout.horizontalSpacing = 6;
		titleRow.setLayout(titleLayout);

		// Title and version keep their sizes but use the typeface inherited from the shell (the pages' font).
		String fontFamily = titleRow.getFont().getFontData()[0].getName();

		Label title = new Label(titleRow, SWT.NONE);
		title.setText("PersoSim");
		Font font = new Font(titleRow.getDisplay(), fontFamily, 24, SWT.BOLD);
		title.setFont(font);
		title.addListener(SWT.Dispose, event -> font.dispose());
		title.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

		Label version = new Label(titleRow, SWT.NONE);
		version.setText(getProductVersion());
		Font font2 = new Font(titleRow.getDisplay(), fontFamily, 12, SWT.NONE);
		version.setFont(font2);
		version.addListener(SWT.Dispose, event -> font2.dispose());
		version.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

		Link link = new Link(container, SWT.NONE);
		link.setText("Further information about PersoSim \ncan be found at: <a href=\"" + PERSOSIM_URL + "\">" + PERSOSIM_URL + "</a>");
		link.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, true, false));
		link.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				try {
					RcpUtils.openInBrowser(new URL(e.text));
				} catch (IOException ex) {
					BasicLogger.logException(AboutDialog.class, ex, LogLevel.ERROR);
					ThemedMessageDialog.openError(container.getShell(), "Error", "Unable to open URL: " + PERSOSIM_URL);
				}
			}
		});

		return container;
	}


	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText("About PersoSim");
		// The CSS engine does not style this dialog. Setting the pages' typeface on the shell before the
		// contents are created lets every child inherit it.
		Font pageFont = FontManager.getFont();
		if (pageFont != null && !pageFont.isDisposed()) {
			newShell.setFont(pageFont);
		}
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent) {
	    Button closeButton = createButton(
	            parent,
	            IDialogConstants.CANCEL_ID,
	            "Close",
	            true);

	    GridData gd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
	    gd.widthHint = 65;
	    gd.heightHint = 25;
	    closeButton.setLayoutData(gd);
	}

	/**
	 * This method returns the bundle version as a String.
	 *
	 * @return version
	 */
	public static String getProductVersion() {
		final IProduct product = Platform.getProduct();
		final Bundle bundle = product.getDefiningBundle();
		final Version version = bundle.getVersion();
		return version.toString();
	}
}