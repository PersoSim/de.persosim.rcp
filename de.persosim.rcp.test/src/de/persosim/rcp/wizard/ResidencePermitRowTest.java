package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Group;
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
import de.persosim.simulator.perso.ProfileNPA01;
import de.persosim.simulator.perso.ProfileEAT01;
import de.persosim.simulator.perso.ProfileEAT03;
import de.persosim.simulator.perso.ProfileEAT04;
import de.persosim.simulator.perso.ProfileEAT05;
import de.persosim.simulator.platform.PersonalizationHelper;

/**
 * The two data groups of a residence permit in the Retrieved Data view. Both are shown for every eAT
 * profile, also where the card does not contain them, so a missing data group is visible in the panel.
 * They are shown for no other document type. The document type (DG1) decides this, and existing data
 * groups are only removed after the user confirms it.
 * <p>
 * Saving keeps the state each data group was read in, which the field alone cannot express:
 * <ul>
 * <li>absent and still empty: stays absent, nothing is created,</li>
 * <li>present but empty: written empty again, so it stays present,</li>
 * <li>absent or empty and a text entered: created with that text.</li>
 * </ul>
 */
public class ResidencePermitRowTest extends SwtTestSupport {

	private static final String DG19 = "DG19: Residence permit I";
	private static final String DG20 = "DG20: Residence permit II";
	private static final String DG1 = "DG1: Document type";

	private Shell shell;
	private EIDPanel panel;

	/** Building a profile needs the crypto provider, which no OSGi runtime sets up here. */
	@BeforeClass
	public static void setUpCrypto() {
		Crypto.setCryptoProvider(ProviderBc.getInstance().getCryptoProviderObject());
	}

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		panel = new EIDPanel(shell);
		panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		shell.setSize(900, 700);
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

	/** An nPA has neither data group, so the row takes no space at all. */
	@Test
	public void testAnIdCardShowsNeither() {
		panel.update(new ProfileNPA01());
		pump();

		assertFalse(DG19 + " is shown for an nPA", isShown(DG19));
		assertFalse(DG20 + " is shown for an nPA", isShown(DG20));
	}

	/** An eAT profile shows both, with the content of its data groups. */
	@Test
	public void testAnEatShowsBothWithTheirContent() {
		panel.update(new ProfileEAT01());
		pump();

		assertTrue(DG19 + " is missing for an eAT", isShown(DG19));
		assertTrue(DG20 + " is missing for an eAT", isShown(DG20));
		assertFalse("DG19 carries no text: " + value(DG19), value(DG19).isEmpty());
		assertFalse("DG20 carries no text: " + value(DG20), value(DG20).isEmpty());
	}

	/** Both fields sit in the same row, i.e. next to each other. */
	@Test
	public void testBothStandNextToEachOther() {
		panel.update(new ProfileEAT01());
		pump();

		assertEquals("the two are not in the same row", group(DG19).getBounds().y, group(DG20).getBounds().y);
		assertTrue("DG20 does not stand right of DG19",
				group(DG20).getBounds().x > group(DG19).getBounds().x);
	}

	/** Switching the document type to a residence permit adds them, empty and as an unsaved change. */
	@Test
	public void testSwitchingToAResidencePermitAddsThem() {
		panel.update(new ProfileNPA01());
		pump();

		enter(DG1, "AR");
		pump();

		assertTrue(DG19 + " was not added", isShown(DG19));
		assertTrue(DG20 + " was not added", isShown(DG20));
		assertEquals("", value(DG19));
		assertTrue("adding them is not an unsaved change", panel.isDirty());
	}

	/** Switching away from a residence permit removes them once the user confirmed it. */
	@Test
	public void testSwitchingAwayRemovesThemAfterConfirmation() {
		panel.update(new ProfileEAT01());
		pump();

		answerDialog("OK");
		enter(DG1, "ID");
		pump();

		assertFalse(DG19 + " is still shown", isShown(DG19));
		assertFalse(DG20 + " is still shown", isShown(DG20));
		assertEquals("the document type did not stay", "ID", value(DG1));
	}

	/** Cancelling that question keeps them and restores the document type. */
	@Test
	public void testCancellingKeepsThemAndTheDocumentType() {
		panel.update(new ProfileEAT01());
		pump();
		String before = value(DG1);

		answerDialog("Cancel");
		enter(DG1, "ID");
		pump();

		assertTrue(DG19 + " was removed although the question was cancelled", isShown(DG19));
		assertEquals("the document type was not put back", before, value(DG1));
	}

	/**
	 * Saving creates only the data group a text was entered into. The second field stayed empty, and an
	 * empty field says nothing about whether the card should contain the data group at all.
	 */
	@Test
	public void testSavingCreatesTheOneThatWasFilled() {
		Personalization perso = new ProfileNPA01();
		panel.update(perso);
		pump();

		enter(DG1, "AR");
		enter(DG19, "ERWERBSTAETIGKEIT GESTATTET");
		pump();
		List<String> skipped = panel.applyChangesToPerso();

		assertTrue("something could not be written: " + skipped, skipped.isEmpty());
		assertTrue("DG19 was not created", PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertFalse("DG20 was created although nothing was entered",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
	}

	/** An eAT profile without those data groups shows the fields as well, empty and marked as missing. */
	@Test
	public void testAnEatWithoutTheDataGroupsStillShowsThem() {
		Personalization perso = new ProfileEAT05();
		assertFalse("this profile is expected to carry no DG19",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertFalse("this profile is expected to carry no DG20",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));

		panel.update(perso);
		pump();

		assertTrue(DG19 + " is not shown although the card is a residence permit", isShown(DG19));
		assertTrue(DG20 + " is not shown although the card is a residence permit", isShown(DG20));
		assertEquals("", value(DG19));
		assertEquals("", value(DG20));
		assertFalse("the field does not say that the data group is missing",
				field(DG19).getToolTipText() == null || field(DG19).getToolTipText().isEmpty());
	}

	/** What was not there stays away: showing a field is not the same as creating its data group. */
	@Test
	public void testAnAbsentDataGroupStaysAbsent() {
		Personalization perso = new ProfileEAT05();
		panel.update(perso);
		pump();

		List<String> skipped = panel.applyChangesToPerso();

		assertTrue("something could not be written: " + skipped, skipped.isEmpty());
		assertFalse("DG19 was created although nothing was entered",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertFalse("DG20 was created although nothing was entered",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
	}

	/** A data group that is present but empty stays present. Present and empty is a state of its own. */
	@Test
	public void testAnEmptyDataGroupIsSavedEmptyAgain() {
		Personalization perso = new ProfileEAT03();
		assertTrue("this profile is expected to carry DG19",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertTrue("this profile is expected to carry DG20",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
		panel.update(perso);
		pump();
		assertEquals("this profile is expected to carry an empty DG19", "", value(DG19));

		List<String> skipped = panel.applyChangesToPerso();

		assertTrue("something could not be written: " + skipped, skipped.isEmpty());
		assertTrue("the empty DG19 was removed instead of kept",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertTrue("the empty DG20 was removed instead of kept",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
	}

	/** Entering a text into a field whose data group is missing is what creates it. */
	@Test
	public void testEnteringATextCreatesTheMissingDataGroup() {
		Personalization perso = new ProfileEAT04();
		assertTrue("this profile is expected to carry DG19",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertFalse("this profile is expected to carry no DG20",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
		panel.update(perso);
		pump();

		enter(DG20, "SIEHE ZUSATZBLATT");
		pump();
		List<String> skipped = panel.applyChangesToPerso();

		assertTrue("something could not be written: " + skipped, skipped.isEmpty());
		assertTrue("DG20 was not created although a text was entered",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
		assertTrue("the data group that was already there is gone",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
	}

	/** And it removes them from a profile that stops being a residence permit. */
	@Test
	public void testSavingRemovesThem() {
		Personalization perso = new ProfileEAT01();
		panel.update(perso);
		pump();

		answerDialog("OK");
		enter(DG1, "ID");
		pump();
		List<String> skipped = panel.applyChangesToPerso();

		assertTrue("something could not be written: " + skipped, skipped.isEmpty());
		assertFalse("DG19 is still there", PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
		assertFalse("DG20 is still there", PersonalizationHelper.hasResidencePermitDataGroup(perso, 20));
	}

	/**
	 * Both may stay empty (regularly so for the document types AF and AS), so an empty field is no finding
	 * and does not block saving the profile.
	 */
	@Test
	public void testEmptyDataGroupsAreAccepted() {
		Personalization perso = new ProfileEAT01();
		panel.update(perso);
		pump();

		enter(DG19, "");
		enter(DG20, "");
		pump();

		panel.validate();
		assertFalse("an empty DG19 is reported as a finding: " + warning(DG19), hasWarning(DG19));
		assertFalse("an empty DG20 is reported as a finding: " + warning(DG20), hasWarning(DG20));
		List<String> skipped = panel.applyChangesToPerso();
		assertTrue("the empty data groups could not be saved: " + skipped, skipped.isEmpty());
		assertTrue("DG19 was removed instead of emptied",
				PersonalizationHelper.hasResidencePermitDataGroup(perso, 19));
	}

	/** @return the finding shown below a field, empty when there is none */
	private String warning(String title) {
		for (Control control : controls(group(title))) {
			if (control instanceof Label label && label.getVisible() && !label.getText().isEmpty()) {
				return label.getText();
			}
		}
		return "";
	}

	/** @return whether a finding is shown below that field */
	private boolean hasWarning(String title) {
		return !warning(title).isEmpty();
	}

	/** @return whether the field of that data group is shown at all */
	private boolean isShown(String title) {
		Group group = group(title);
		Object data = group.getLayoutData();
		boolean excluded = data instanceof GridData gridData && gridData.exclude;
		return group.getVisible() && !excluded;
	}

	/** Enters a value into a field the way a user does, so the panel's listeners run. */
	private void enter(String title, String value) {
		Text field = field(title);
		field.setText(value);
		field.notifyListeners(SWT.Modify, new Event());
	}

	private String value(String title) {
		return field(title).getText();
	}

	/**
	 * @param title the field's label
	 * @return its frame, found without the change marker the title carries while the value differs from
	 *         the loaded one
	 */
	private Group group(String title) {
		for (Control control : controls(shell)) {
			if (control instanceof Group group && title.equals(group.getText().replace("*", "").trim())) {
				return group;
			}
		}
		throw new AssertionError("no field '" + title + "' in the panel");
	}

	private Text field(String title) {
		for (Control control : controls(group(title))) {
			if (control instanceof Text text) {
				return text;
			}
		}
		throw new AssertionError("field '" + title + "' has no text control");
	}

	/** Presses the named button of the modal dialog as soon as it is up. */
	private void answerDialog(String label) {
		display.timerExec(200, new Runnable() {
			@Override
			public void run() {
				for (Shell candidate : display.getShells()) {
					if (candidate == shell || candidate.isDisposed() || !candidate.isVisible()) {
						continue;
					}
					for (Control control : controls(candidate)) {
						if (control instanceof Button button && label.equals(button.getText().replace("&", ""))) {
							button.notifyListeners(SWT.Selection, new Event());
							return;
						}
					}
				}
				if (!display.isDisposed()) {
					display.timerExec(200, this);
				}
			}
		});
	}

	private static List<Control> controls(Composite root) {
		List<Control> all = new ArrayList<>();
		for (Control child : root.getChildren()) {
			all.add(child);
			if (child instanceof Composite composite) {
				all.addAll(controls(composite));
			}
		}
		return all;
	}
}
