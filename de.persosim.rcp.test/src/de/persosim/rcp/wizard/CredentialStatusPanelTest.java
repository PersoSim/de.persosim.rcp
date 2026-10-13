package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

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
import de.persosim.simulator.cardobjects.AuthObjectIdentifier;
import de.persosim.simulator.cardobjects.CardObject;
import de.persosim.simulator.cardobjects.CardObjectUtils;
import de.persosim.simulator.cardobjects.ChangeablePasswordAuthObject;
import de.persosim.simulator.cardobjects.MasterFile;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.DefaultPersoGt;
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.perso.ProfileNPA12;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.protocols.Tr03110;

/**
 * Tests the live "Reset Counter" of the Simulation page's Credential Status: it is the PUK's own reset
 * retry counter, shown from the selected profile before the simulation starts and re-read on every
 * refresh, which the simulator event listener triggers after each processed APDU.
 */
public class CredentialStatusPanelTest extends SwtTestSupport {

	/** The PUK reset counter every profile offered on the Profile Selection page ships. */
	private static final int PUK_USES = 10;
	/** Position of the counter fields: PIN row first, PUK row second. */
	private static final int PIN_RETRIES = 0;
	private static final int PUK_RESET_COUNT = 1;

	private Shell shell;
	private CredentialStatusPanel panel;

	@BeforeClass
	public static void setUpCrypto() {
		// Building a personalization reconstructs its key pairs, which needs a crypto provider.
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		panel = new CredentialStatusPanel(shell, SWT.NONE);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		shell.setSize(700, 400);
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

	/**
	 * Before the simulation starts the counters are the selected profile's own values. The in-process
	 * simulator already runs with the application's default profile then, and its card must not be shown.
	 */
	@Test
	public void testTheInitialPukResetCountIsShownBeforeTheStart() {
		panel.setSimulationRunning(false);
		panel.setPerso(new ProfileNPA12());
		panel.refresh();
		pump();

		assertEquals("Reset Counter", Integer.toString(PUK_USES), counter(PUK_RESET_COUNT));
		assertEquals("Retries left", "3", counter(PIN_RETRIES));
	}

	/**
	 * Every refresh reads the counter again, so a decrement on the card (as unblocking the PIN causes)
	 * reaches the display. The simulator event listener takes this path after each APDU.
	 */
	@Test
	public void testADecrementedCounterIsShownOnTheNextRefresh() {
		Personalization perso = new ProfileNPA12();
		panel.setPerso(perso);
		panel.refresh();
		pump();

		puk(perso).decrementResetRetryCounter();
		panel.refresh();
		pump();

		assertEquals("Reset Counter", Integer.toString(PUK_USES - 1), counter(PUK_RESET_COUNT));
	}

	/**
	 * A profile whose PUK has no reset counter leaves the field empty, as before. Every offered profile ships one
	 * now. The reference card {@link DefaultPersoGt} is the one that does not.
	 */
	@Test
	public void testAProfileWithoutAPukCounterShowsNothing() {
		panel.setPerso(new DefaultPersoGt());
		panel.refresh();
		pump();

		assertEquals("Reset Counter", "", counter(PUK_RESET_COUNT));
		assertEquals("Retries left", "3", counter(PIN_RETRIES));
	}

	/** Without a profile the panel shows nothing at all, not even the previous profile's counter. */
	@Test
	public void testWithoutAProfileTheCountersAreEmpty() {
		panel.setPerso(new ProfileNPA12());
		panel.refresh();
		pump();

		panel.setPerso(null);
		panel.refresh();
		pump();

		assertEquals("Reset Counter", "", counter(PUK_RESET_COUNT));
		assertEquals("Retries left", "", counter(PIN_RETRIES));
	}

	/**
	 * A refresh that finds the same status must not touch the fields: the simulator reports every processed
	 * APDU and hardly any of them changes a credential, so only a real change is written (and repainted).
	 */
	@Test
	public void testOnlyAChangedValueIsWritten() {
		Personalization perso = new ProfileNPA12();
		panel.setPerso(perso);
		panel.refresh();
		pump();
		int[] writes = new int[1];
		for (Control control : controls(panel)) {
			if (control instanceof Text text) {
				text.addModifyListener(e -> writes[0]++);
			}
		}

		panel.refresh();
		panel.refresh();
		pump();
		assertEquals("an unchanged status must not be written", 0, writes[0]);

		puk(perso).decrementResetRetryCounter();
		panel.refresh();
		pump();

		assertEquals("the changed counter was not written", 1, writes[0]);
		assertEquals("Reset Counter", Integer.toString(PUK_USES - 1), counter(PUK_RESET_COUNT));
	}

	/**
	 * The rule behind the panel: while the simulation runs the counters are the running card's, otherwise the
	 * selected profile's (the base right after loading and again after a stop). A simulation without a card
	 * falls back to the profile as well.
	 */
	@Test
	public void testWhereTheCountersAreReadFrom() {
		MasterFile live = PersonalizationHelper.getMasterFile(new ProfileNPA12());
		MasterFile profile = PersonalizationHelper.getMasterFile(new ProfileNPA01());

		assertSame("before the start the profile decides", profile,
				CredentialStatusPanel.counterSource(false, live, profile));
		assertSame("while running the card decides", live,
				CredentialStatusPanel.counterSource(true, live, profile));
		assertSame("no card yet: the profile is the fallback", profile,
				CredentialStatusPanel.counterSource(true, null, profile));
	}

	/** @return the PUK object of the given personalization */
	private static ChangeablePasswordAuthObject puk(Personalization perso) {
		CardObject object = CardObjectUtils.findObject(PersonalizationHelper.getMasterFile(perso),
				new AuthObjectIdentifier(Tr03110.ID_PUK));
		assertNotNull("no PUK object in the profile", object);
		return (ChangeablePasswordAuthObject) object;
	}

	/**
	 * @param index the counter's position, {@link #PIN_RETRIES} or {@link #PUK_RESET_COUNT}
	 * @return the text of that counter field
	 */
	private String counter(int index) {
		List<Text> counters = new ArrayList<>();
		for (Control control : controls(panel)) {
			if (control instanceof Text text && isCounter(text)) {
				counters.add(text);
			}
		}
		assertEquals("unexpected number of counter fields", 2, counters.size());
		return counters.get(index).getText().trim();
	}

	/** @return whether the field is a counter field, i.e. the label above it names a counter */
	private static boolean isCounter(Text field) {
		for (Control sibling : field.getParent().getChildren()) {
			if (sibling instanceof Label label
					&& (label.getText().startsWith("Retries left") || label.getText().startsWith("Reset Counter"))) {
				return true;
			}
		}
		return false;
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
