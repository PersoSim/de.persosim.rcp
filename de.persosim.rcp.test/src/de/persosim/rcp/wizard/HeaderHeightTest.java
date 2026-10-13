package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.ProviderBc;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;
import de.persosim.simulator.perso.ProfileNPA01;

/**
 * The header row of the Retrieved Data panel keeps its height when "Expert Mode" is switched. The
 * "Export to JSON" button that comes and goes with it is a push button, taller than the title and the
 * checkbox, and must not make the row grow (on GTK the row is 33 px high without the button and 46 px
 * with it).
 */
public class HeaderHeightTest extends SwtTestSupport {

	private Shell shell;

	@BeforeClass
	public static void setUpCrypto() {
		// Building a personalization reconstructs its key pairs, which needs a crypto provider.
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** Switching expert mode on and off again changes neither the row's height nor where the checkbox is. */
	@Test
	public void testExpertModeDoesNotChangeTheHeaderHeight() {
		RetrievedDataPanel panel = panel();
		Button expertMode = button(panel, "Expert Mode");
		Button export = button(panel, "Export to JSON");
		Composite headerBar = expertMode.getParent();

		int height = headerBar.getSize().y;
		Rectangle checkbox = expertMode.getBounds();
		assertFalse("the export button is shown without expert mode", export.isVisible());

		setExpertMode(expertMode, true);
		assertTrue("the export button is not shown in expert mode", export.isVisible());
		assertEquals("the header row changed its height", height, headerBar.getSize().y);
		assertEquals("the checkbox moved", checkbox, expertMode.getBounds());

		setExpertMode(expertMode, false);
		assertFalse("the export button is still shown", export.isVisible());
		assertEquals("the header row changed its height", height, headerBar.getSize().y);
		assertEquals("the checkbox moved", checkbox, expertMode.getBounds());
	}

	/** The hidden button reserves the height of a push button, so the row is as high as with it from the start. */
	@Test
	public void testTheRowIsAsHighAsAPushButtonFromTheStart() {
		RetrievedDataPanel panel = panel();
		Button export = button(panel, "Export to JSON");
		Composite headerBar = export.getParent();
		GridLayout layout = (GridLayout) headerBar.getLayout();

		int buttonHeight = export.computeSize(SWT.DEFAULT, SWT.DEFAULT).y;
		assertTrue("the row is lower than a push button", headerBar.getSize().y >= buttonHeight + 2 * layout.marginHeight);
		// GTK gives a button a minimum width of 2 px even with a width hint of 0 (the same 2 px the title
		// loses in the probe), so the hidden button is not exactly 0 wide. It only has to take negligible
		// room compared with its natural width.
		int naturalWidth = export.computeSize(SWT.DEFAULT, SWT.DEFAULT).x;
		assertTrue("the hidden button takes width: " + export.getSize().x + " of " + naturalWidth,
				export.getSize().x <= naturalWidth / 10);
	}

	private void setExpertMode(Button expertMode, boolean on) {
		expertMode.setSelection(on);
		expertMode.notifyListeners(SWT.Selection, null);
		pump();
	}

	private RetrievedDataPanel panel() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		RetrievedDataPanel panel = new RetrievedDataPanel(shell, true);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(1200, 800);
		shell.open();
		panel.update(new ProfileNPA01());
		pump();
		return panel;
	}

	/** @return the button below the root that carries the text */
	private static Button button(Composite root, String text) {
		Button found = find(root, text);
		assertNotNull("no button '" + text + "'", found);
		return found;
	}

	private static Button find(Composite parent, String text) {
		for (Control child : parent.getChildren()) {
			if (child instanceof Button button && text.equals(button.getText())) {
				return button;
			}
			if (child instanceof Composite composite) {
				Button found = find(composite, text);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}
}
