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
 * That the window shows its own caption from its first frame.
 * <p>
 * The caption belongs to the window manager, so no widget rule colours it. If it is set only by the
 * deferred styling passes, about 60 ms after the window is on screen, the top of the window first shows
 * the system's grey and then the sheet's colour. That flip is one half of what a user sees as a flicker
 * right after the window appears.
 * <p>
 * The other half, the window being visible for 31 to 47 ms before it is painted, is not addressed here;
 * {@link LifeCycle#colourTheCaptionBeforeTheWindowAppears} explains why: every attempt to hold the window
 * back until it is painted arrived after the launcher had taken its splash down, so an empty window became
 * an empty screen. The test checks the rule: the application's window is treated, a dialog is not, and the
 * caption may be set before the window is visible, which the ordinary path refuses.
 */
public class WindowRevealTest extends SwtTestSupport {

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
		Shell shell = new Shell(display, SWT.SHELL_TRIM);
		shell.setSize(400, 300);
		new org.eclipse.swt.widgets.Composite(shell, SWT.NONE);
		try {
			LifeCycle.holdBackUntilPainted(shell);
			assertEquals("held back before it was shown", 0, shell.getAlpha());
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
