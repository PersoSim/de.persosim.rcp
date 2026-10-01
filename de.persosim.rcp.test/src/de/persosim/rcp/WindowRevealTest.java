package de.persosim.rcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Shell;
import org.junit.Test;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.rcp.test.SwtTestSupport;

/**
 * That the window is not seen before it is painted, and shows its own caption from its first frame.
 * <p>
 * The window is held back transparent and shown once something inside it was painted
 * ({@link LifeCycle#showTheWindowOnlyWhenItIsPainted}), with the caption (which belongs to the window
 * manager and no widget rule colours) set at the same time, while the window is on screen but not yet
 * visible. The test checks the rule: the window ends up visible whatever happens, a window held back
 * before it is ever shown is released too, a borderless popup is left alone, and the application's window
 * is recognised while a dialog is not. Timing and caption colour are not asserted. They are documented at
 * the mechanism.
 */
public class WindowRevealTest extends SwtTestSupport {

	/**
	 * Whether this display can make a window transparent, which is not the application's decision.
	 * <p>
	 * On GTK {@code Shell.setAlpha} checks {@code gdk_screen_is_composited} first and does nothing without
	 * a compositor, while {@code getAlpha} then returns 255 (see the org.eclipse.swt.gtk.linux source). That
	 * is the normal state of a build server on Xvfb. The window stays opaque there, so the test asks the
	 * platform.
	 *
	 * @return whether a shell of this display can be made transparent
	 */
	private boolean honoursAlpha() {
		Shell probe = new Shell(display, SWT.SHELL_TRIM);
		try {
			probe.setAlpha(0);
			return probe.getAlpha() != 255;
		} finally {
			probe.dispose();
			pump();
		}
	}

	@Test
	public void testTheApplicationWindowIsRecognisedWhileItIsShown() {
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		try {
			ThemeApplier.markApplicationWindow(shell);
			assertTrue("the mark is what the filter hangs on", ThemeApplier.isApplicationWindow(shell));
		} finally {
			shell.dispose();
			pump();
		}
	}

	@Test
	public void testADialogIsNoApplicationWindow() {
		Shell dialog = new Shell(display, SWT.SHELL_TRIM);
		try {
			assertFalse("only the window that was marked is the application's",
					ThemeApplier.isApplicationWindow(dialog));
		} finally {
			dialog.dispose();
			pump();
		}
	}

	/**
	 * The caption is set from the {@code SWT.Show} filter, i.e. while the shell is not visible yet, which the
	 * ordinary path refuses. The second argument of {@link ThemeApplier#applyTitleBar(Shell, boolean)} allows
	 * this, and it must not throw there, whatever the window manager then does with it.
	 */
	@Test
	public void testTheCaptionMayBeSetBeforeTheWindowIsShown() {
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		try {
			ThemeApplier.markApplicationWindow(shell);
			ThemeApplier.applyTitleBar(shell, true);
			assertFalse("the shell has to survive it", shell.isDisposed());
		} finally {
			shell.dispose();
			pump();
		}
	}

	/** Whatever happens, the window ends up visible. This must never fail. */
	@Test
	public void testTheWindowEndsUpVisible() {
		LifeCycle.showTheWindowOnlyWhenItIsPainted(display);
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		shell.setSize(400, 300);
		new org.eclipse.swt.widgets.Composite(shell, SWT.NONE);
		try {
			shell.setVisible(true);
			long deadline = System.currentTimeMillis() + 4L * LifeCycle.REVEAL_DEADLINE_MS;
			while (shell.getAlpha() != 255 && System.currentTimeMillis() < deadline) {
				if (!display.readAndDispatch()) {
					display.sleep();
				}
			}
			assertEquals("a window that is never given back would be worse than any flicker", 255,
					shell.getAlpha());
		} finally {
			shell.dispose();
			pump();
		}
	}

	/** A borderless popup (the own drop-downs) is built with its content and must not be touched. */
	@Test
	public void testABorderlessPopupIsNotHeldBack() {
		LifeCycle.showTheWindowOnlyWhenItIsPainted(display);
		Shell popup = new Shell(display, SWT.NO_TRIM);
		popup.setSize(200, 100);
		try {
			popup.setVisible(true);
			assertEquals("a popup is shown as it always was", 255, popup.getAlpha());
		} finally {
			popup.dispose();
			pump();
		}
	}

	/**
	 * The window can be held back before it is ever shown. The part uses this path because not every
	 * appearance sends a Show event. It has to end up visible all the same.
	 */
	@Test
	public void testAWindowHeldBackBeforeItIsShownIsGivenBack() {
		LifeCycle.showTheWindowOnlyWhenItIsPainted(display);
		boolean transparencyWorks = honoursAlpha();
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		shell.setSize(400, 300);
		new org.eclipse.swt.widgets.Composite(shell, SWT.NONE);
		try {
			LifeCycle.holdBackUntilPainted(shell);
			if (transparencyWorks) {
				assertEquals("held back before it was shown", 0, shell.getAlpha());
			} else {
				assertEquals("without transparency the window is left alone", 255, shell.getAlpha());
			}
			// Twice must cost nothing: the part and the Show filter both ask for it.
			LifeCycle.holdBackUntilPainted(shell);
			shell.setVisible(true);
			long deadline = System.currentTimeMillis() + 4L * LifeCycle.REVEAL_DEADLINE_MS;
			while (shell.getAlpha() != 255 && System.currentTimeMillis() < deadline) {
				if (!display.readAndDispatch()) {
					display.sleep();
				}
			}
			assertEquals("a window held back before the Show event is given back too", 255, shell.getAlpha());
		} finally {
			shell.dispose();
			pump();
		}
	}

	/** Installing the filter twice must be harmless: the life cycle runs once, tests do not. */
	@Test
	public void testInstallingTheFilterTwiceIsHarmless() {
		LifeCycle.showTheWindowOnlyWhenItIsPainted(display);
		LifeCycle.showTheWindowOnlyWhenItIsPainted(display);
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		shell.setSize(300, 200);
		try {
			ThemeApplier.markApplicationWindow(shell);
			shell.setVisible(true);
			long deadline = System.currentTimeMillis() + 4L * LifeCycle.REVEAL_DEADLINE_MS;
			while (shell.getAlpha() != 255 && System.currentTimeMillis() < deadline) {
				if (!display.readAndDispatch()) {
					display.sleep();
				}
			}
			assertEquals("installing it twice must not keep the window invisible", 255, shell.getAlpha());
		} finally {
			shell.dispose();
			pump();
		}
	}
}
