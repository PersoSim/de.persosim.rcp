package de.persosim.rcp.dialogs;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

import org.eclipse.core.runtime.IProduct;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.layout.FormAttachment;
import org.eclipse.swt.layout.FormData;
import org.eclipse.swt.layout.FormLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Shell;
import org.osgi.framework.Bundle;
import org.osgi.framework.Version;
import org.eclipse.swt.widgets.Button;
import org.eclipse.jface.dialogs.IDialogConstants;

import de.persosim.rcp.utils.RcpUtils;
import jakarta.inject.Inject;

public class AboutDialog extends Dialog {

	public static final String PERSOSIM_URL = "http://www.persosim.de";
	private static final String FONT_NAME = "Helvetica";

	private Image image = null;

	@Inject
	public AboutDialog(Shell parentShell) {
		super(parentShell);

		try {
			URL url = new URL("platform:/plugin/de.persosim.rcp/icons/PersoSim_Logo_48_white-background.png");
			InputStream inputStream = url.openConnection().getInputStream();
			image = new Image(Display.getDefault(), inputStream);

			ImageData imgData = image.getImageData().scaledTo(40, 40);
			image.dispose();
			image = new Image(Display.getDefault(), imgData);
		} catch (IOException e) {
			e.printStackTrace();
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
	protected Control createDialogArea(Composite parentComposite) {
		Composite container = (Composite) super.createDialogArea(parentComposite);
		container.setLayout(new org.eclipse.swt.layout.GridLayout(1, false));

		Composite upper = new Composite(container, SWT.NONE);
		upper.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		FormLayout layout = new FormLayout();
		layout.marginHeight = 5;
		layout.marginWidth = 5;
		upper.setLayout(layout);

		Label label1 = new Label(upper, SWT.NONE);
		label1.setImage(image);

		FormData fd1 = new FormData();
		fd1.left = new FormAttachment(0, 0);
		fd1.top = new FormAttachment(0, 0);
		label1.setLayoutData(fd1);

		Label label2 = new Label(upper, SWT.NONE);
		label2.setText("PersoSim");
		Font font = new Font(upper.getDisplay(), FONT_NAME, 24, SWT.BOLD);
		label2.setFont(font);
		label2.addListener(SWT.Dispose, event -> font.dispose());

		FormData fd2 = new FormData();
		fd2.left = new FormAttachment(label1, 10);
		fd2.top = new FormAttachment(label1, 0, SWT.CENTER);
		label2.setLayoutData(fd2);

		Label label3 = new Label(upper, SWT.NONE);
		label3.setText(getProductVersion());
		Font font2 = new Font(upper.getDisplay(), FONT_NAME, 12, SWT.NONE);
		label3.setFont(font2);
		label3.addListener(SWT.Dispose, event -> font2.dispose());

		FormData fd3 = new FormData();
		fd3.left = new FormAttachment(label2, 5);
		fd3.top = new FormAttachment(label1, 0, SWT.CENTER);
		label3.setLayoutData(fd3);
		Composite lower = new Composite(container, SWT.NONE);
		lower.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		lower.setLayout(new org.eclipse.swt.layout.GridLayout(1, false));

		Link link = new Link(lower, SWT.NONE);
		link.setText("Further information about PersoSim \ncan be found at: <a href=\"" + PERSOSIM_URL + "\">" + PERSOSIM_URL + "</a>");
		link.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		link.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				try {
					RcpUtils.openInBrowser(new URL(e.text));
				} catch (IOException ex) {
					ex.printStackTrace();
					MessageDialog.openError(container.getShell(), "Error", "Unable to open URL: " + PERSOSIM_URL);
				}
			}
		});

		return container;
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText("About PersoSim");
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