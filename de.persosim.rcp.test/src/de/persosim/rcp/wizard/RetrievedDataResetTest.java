package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.globaltester.cryptoprovider.Crypto;
import org.globaltester.cryptoprovider.bc.ProviderBc;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.ProfileId;
import de.persosim.simulator.perso.ProfileNPA01;

/**
 * Tests that the Retrieved Data panel empties itself when no profile can be shown: a profile kind that
 * ships none (no kind does today), an empty profile history list or a profile that fails to load. The data
 * of the previously selected profile must not stay on screen.
 */
public class RetrievedDataResetTest extends SwtTestSupport {

	/** What the trust-point section shows without a certificate: a placeholder, not leftover data. */
	private static final String NO_TRUST_ANCHOR = "<none>";
	/** A value of {@link ProfileNPA01} that is easy to recognise in the panel. */
	private static final String PROFILE_NPA_01_FAMILY_NAME = "MUSTERMANN";
	private static final String PROFILE_NAME = "nPA_01_E-MUSTERMANN.perso";

	private Shell shell;
	private RetrievedDataPanel panel;

	@BeforeClass
	public static void setUpCrypto() {
		// Building a personalization reconstructs its key pairs, which needs a crypto provider.
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		panel = new RetrievedDataPanel(shell, true);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(1200, 800);
		shell.open();
		pump();
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
		pump();
	}

	/** Without a profile every value field is empty, and nothing of the previous one remains. */
	@Test
	public void testUpdateWithoutProfileClearsTheShownData() {
		panel.update(profile());
		pump();
		assertTrue("the profile's data are not shown at all: " + values(),
				values().contains(PROFILE_NPA_01_FAMILY_NAME));

		panel.update(null);
		pump();

		List<String> left = values();
		assertFalse("the previous profile's data are still shown: " + left, left.contains(PROFILE_NPA_01_FAMILY_NAME));
		assertTrue("value fields still carry content: " + left, left.isEmpty());
	}

	/** {@link RetrievedDataPanel#clear()} is the same reset, and the wizard calls it. */
	@Test
	public void testClearIsTheSameReset() {
		panel.update(profile());
		pump();

		panel.clear();
		pump();

		assertTrue("value fields still carry content: " + values(), values().isEmpty());
	}

	/** The header must not keep naming a profile that is no longer shown. */
	@Test
	public void testTheHeaderDropsTheProfileName() {
		panel.setProfileName(PROFILE_NAME);
		panel.update(profile());
		pump();
		assertTrue("the profile name is not in the header: " + headers(), headers().contains(PROFILE_NAME));

		panel.setProfileName(null);
		panel.update(null);
		pump();

		assertFalse("the header still names the profile: " + headers(), headers().contains(PROFILE_NAME));
	}

	/**
	 * The header names the profile's id (not its class) next to the file name: "Retrieved Data - nPA_01
	 * (nPA_01_E-MUSTERMANN.perso)" for the profile of this test.
	 */
	@Test
	public void testTheHeaderNamesTheProfileIdAndFile() {
		panel.setProfileName(PROFILE_NAME);
		panel.update(profile());
		pump();

		String expected = "Retrieved Data - " + ProfileId.NPA_01.id() + " (" + PROFILE_NAME + ")";
		assertTrue("the header does not read '" + expected + "': " + headers(), headers().contains(expected));
	}

	/** A reset profile leaves no unsaved change behind, so it cannot block "Start Simulation". */
	@Test
	public void testTheResetPanelIsNotDirty() {
		panel.update(profile());
		pump();

		panel.update(null);
		pump();

		assertFalse("the emptied panel reports changes", panel.isDirty());
	}

	private static Personalization profile() {
		return new ProfileNPA01();
	}

	/**
	 * @return the texts of all value fields below the panel that contain data. A blank field and the
	 *         trust-point placeholder count as empty
	 */
	private List<String> values() {
		List<String> values = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof Text text && !text.isDisposed() && !text.getText().isBlank()
					&& !NO_TRUST_ANCHOR.equals(text.getText().trim())) {
				values.add(text.getText().trim());
			}
		}
		return values;
	}

	/** @return the texts of all labels below the panel, joined, including the header */
	private String headers() {
		StringBuilder texts = new StringBuilder();
		for (Control control : controls(panel)) {
			if (control instanceof Label label && !label.isDisposed()) {
				texts.append(label.getText()).append(" | ");
			}
		}
		return texts.toString();
	}

	private static List<Control> controls(Composite root) {
		List<Control> all = new ArrayList<>();
		collect(root, all);
		return all;
	}

	private static void collect(Composite parent, List<Control> all) {
		for (Control child : parent.getChildren()) {
			all.add(child);
			if (child instanceof Composite composite) {
				collect(composite, all);
			}
		}
	}
}
