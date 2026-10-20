package de.persosim.rcp.wizard;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.persosim.rcp.test.SwtTestSupport;

/**
 * Checks that the title of the Retrieved Data header does not run into the buttons next to it. A
 * label's minimum width is the width of its text, so a long title ("Edit Retrieved Data - nPA_06
 * (nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso)") pushes "Export to JSON", "Done" and "Expert Mode" out of
 * the row and is drawn underneath them unless it yields.
 * <p>
 * The test builds the same row as {@code createHeaderBar}: four columns, the title with
 * {@code widthHint = 1} so it yields, the three controls at their own size.
 */
public class HeaderTitleFitTest extends SwtTestSupport {

	/** The longest title the application really shows: the profile with the longest file name, editing. */
	private static final String LONG_TITLE =
			"Edit Retrieved Data - nPA_06 (nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso)";

	private Shell shell;
	private Composite headerBar;
	private Label title;
	private Button[] controls;

	@Before
	public void setUp() {
		shell = new Shell(display);
		shell.setLayout(new GridLayout(1, false));
		headerBar = new Composite(shell, SWT.NONE);
		headerBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout layout = new GridLayout(4, false);
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		headerBar.setLayout(layout);

		title = new Label(headerBar, SWT.NONE);
		title.setText(LONG_TITLE);
		GridData titleData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		titleData.widthHint = 1;
		title.setLayoutData(titleData);

		controls = new Button[3];
		String[] texts = { "Export to JSON", "Done", "Expert Mode" };
		for (int i = 0; i < controls.length; i++) {
			controls[i] = new Button(headerBar, i == 2 ? SWT.CHECK : SWT.PUSH);
			controls[i].setText(texts[i]);
			controls[i].setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
		}
		headerBar.addListener(SWT.Resize, e -> LabelTexts.showShortened(title, LONG_TITLE,
				title.getBounds().width));
	}

	@After
	public void tearDown() {
		if (shell != null && !shell.isDisposed()) {
			shell.dispose();
		}
	}

	private void layoutAt(int width) {
		shell.setSize(width, 120);
		shell.layout(true, true);
		pump();
		LabelTexts.showShortened(title, LONG_TITLE, title.getBounds().width);
		pump();
	}

	/** Whatever the width, the title must end before the first button starts. */
	@Test
	public void testTheTitleNeverReachesTheButtons() {
		for (int width : new int[] { 1400, 1000, 800, 700, 600, 500, 400 }) {
			layoutAt(width);
			Rectangle titleBounds = title.getBounds();
			for (Button control : controls) {
				Rectangle controlBounds = control.getBounds();
				assertTrue("the title runs into '" + control.getText() + "' at width " + width + ": "
						+ titleBounds + " / " + controlBounds,
						titleBounds.x + titleBounds.width <= controlBounds.x);
			}
		}
	}

	/** The buttons keep their own width. Only the title yields. */
	@Test
	public void testTheButtonsKeepTheirSize() {
		layoutAt(1400);
		int[] wide = new int[controls.length];
		for (int i = 0; i < controls.length; i++) {
			wide[i] = controls[i].getBounds().width;
		}

		layoutAt(500);

		for (int i = 0; i < controls.length; i++) {
			assertEquals("'" + controls[i].getText() + "' was squeezed", wide[i],
					controls[i].getBounds().width);
		}
	}

	/** What does not fit is cut with an ellipsis, and what is shown is a beginning of the real title. */
	@Test
	public void testATooNarrowRowShortensTheTitle() {
		layoutAt(500);

		String shown = title.getText();
		assertNotEquals("the title was not shortened: " + shown, LONG_TITLE, shown);
		assertTrue("a shortened title must say so: " + shown, shown.endsWith(LabelTexts.ELLIPSIS));
		assertTrue("the shortened title is not a beginning of the full one: " + shown,
				LONG_TITLE.startsWith(shown.substring(0, shown.length() - 1)));
	}

	/** With room to spare the title is shown as it is. */
	@Test
	public void testAWideRowShowsTheWholeTitle() {
		layoutAt(1400);

		assertEquals(LONG_TITLE, title.getText());
	}
}
