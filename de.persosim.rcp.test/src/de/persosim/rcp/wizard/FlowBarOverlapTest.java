package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;

/**
 * The flow bar's three step labels must never overlap, whatever the selected profile is called. They did:
 * with the profile file names introduced in 2026-09 the first label ("Profile: nPA_06
 * (nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso)") ran straight into the second one, because each label was
 * given its natural width and only centred under its dot.
 */
public class FlowBarOverlapTest extends SwtTestSupport {

	/** The text that showed the problem, as the wizard builds it. */
	/** The longest first label the application really shows: the profile id and the longest file name. */
	private static final String LONG_PROFILE = "Profile: nPA_06 (nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso)";

	private Shell shell;
	private Composite row;
	private Label[] labels;

	@Before
	public void setUp() {
		shell = new Shell(display);
		row = new Composite(shell, SWT.NONE);
		row.setLayout(new ProcessWizard.DotCenteredLayout());
		labels = new Label[3];
		String[] texts = { LONG_PROFILE, "Technology: Remote IFD - Standard Reader", "Simulation stopped" };
		for (int i = 0; i < labels.length; i++) {
			labels[i] = new Label(row, SWT.CENTER);
			labels[i].setData("de.persosim.rcp.flowLabel.fullText", texts[i]);
			labels[i].setToolTipText(texts[i]);
			labels[i].setText(texts[i]);
		}
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
	}

	private void layoutAt(int width) {
		shell.setLayout(new org.eclipse.swt.layout.GridLayout(1, false));
		GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
		data.widthHint = width;
		row.setLayoutData(data);
		shell.setSize(width + 40, 120);
		shell.layout(true, true);
		pump();
	}

	/** Whatever the width, no two labels may share a pixel. */
	@Test
	public void testTheLabelsNeverOverlap() {
		for (int width : new int[] { 1200, 900, 700, 560, 420, 300, 200 }) {
			layoutAt(width);
			for (int i = 1; i < labels.length; i++) {
				Rectangle left = labels[i - 1].getBounds();
				Rectangle right = labels[i].getBounds();
				assertTrue("labels " + (i - 1) + " and " + i + " overlap at width " + width + ": "
						+ left + " / " + right, left.x + left.width <= right.x);
			}
		}
	}

	/** And none of them may stick out of the row. */
	@Test
	public void testNoLabelLeavesTheRow() {
		for (int width : new int[] { 900, 560, 300 }) {
			layoutAt(width);
			int clientWidth = row.getClientArea().width;
			for (Label label : labels) {
				Rectangle bounds = label.getBounds();
				assertTrue("a label starts left of the row at width " + width, bounds.x >= 0);
				assertTrue("a label ends right of the row at width " + width + ": " + bounds + " in "
						+ clientWidth, bounds.x + bounds.width <= clientWidth);
			}
		}
	}

	/** Text that does not fit is shortened, and the full text stays available in the tooltip. */
	@Test
	public void testATooLongTextIsShortenedAndKeptInTheTooltip() {
		layoutAt(420);

		assertFalse("the long text was not shortened: " + labels[0].getText(),
				LONG_PROFILE.equals(labels[0].getText()));
		assertTrue("a shortened text must say so: " + labels[0].getText(), labels[0].getText().endsWith("…"));
		assertTrue("the shortened text is not a beginning of the full one: " + labels[0].getText(),
				LONG_PROFILE.startsWith(labels[0].getText().substring(0, labels[0].getText().length() - 1)));
		assertEquals("the full text must stay in the tooltip", LONG_PROFILE, labels[0].getToolTipText());
	}

	/** With room to spare nothing is touched, so the ordinary case reads exactly as before. */
	@Test
	public void testWithRoomToSpareTheTextsAreUntouched() {
		layoutAt(1400);

		assertEquals(LONG_PROFILE, labels[0].getText());
		assertEquals("Technology: Remote IFD - Standard Reader", labels[1].getText());
		assertEquals("Simulation stopped", labels[2].getText());
	}
}
