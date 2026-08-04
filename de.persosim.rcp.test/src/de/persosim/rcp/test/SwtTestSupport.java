package de.persosim.rcp.test;

import org.eclipse.swt.SWTError;
import org.eclipse.swt.widgets.Display;
import org.junit.AfterClass;
import org.junit.Assume;
import org.junit.BeforeClass;

/**
 * Base for tests of real SWT widgets: provides the display and skips the whole test class when none
 * can be created, so a headless build stays green.
 * <p>
 * One display per class: creating and disposing one per test method makes GTK complain
 * ({@code gdk_threads_set_lock_functions} assertions).
 */
public abstract class SwtTestSupport {

	/** The display shared by all tests of a class; {@code null} while none could be created. */
	protected static Display display;

	@BeforeClass
	public static void requireDisplay() {
		try {
			display = new Display();
		} catch (SWTError | UnsatisfiedLinkError e) {
			Assume.assumeNoException("SWT needs a display, skipping the UI tests", e);
		}
	}

	@AfterClass
	public static void disposeDisplay() {
		if (display != null && !display.isDisposed()) {
			display.dispose();
		}
		display = null;
	}

	protected SwtTestSupport() {
		// constructor to hide the implicit public one
	}

	/** Runs the pending events, so the widgets are laid out before anything is measured. */
	protected static void pump() {
		while (display.readAndDispatch()) {
			// let the widgets settle
		}
	}
}
