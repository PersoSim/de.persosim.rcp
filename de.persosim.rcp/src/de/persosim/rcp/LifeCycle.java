package de.persosim.rcp;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

import org.eclipse.e4.core.contexts.IEclipseContext;
import org.eclipse.e4.ui.internal.workbench.swt.IEventLoopAdvisor;
import org.eclipse.e4.ui.model.application.MApplication;
import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.workbench.IWorkbench;
import org.eclipse.e4.ui.workbench.lifecycle.PostContextCreate;
import org.eclipse.e4.ui.workbench.lifecycle.ProcessAdditions;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.rcp.utils.UiTheme;
import de.persosim.simulator.log.PersoSimLogTags;

/**
 * This implements logging of event loop exceptions as described
 * in https://stackoverflow.com/questions/48209573/custom-error-dialog-in-eclipse-e4-application
 * 
 * The use of the internal IEventLoopAdvisor seems to be the only valid solution at this time.
 */
public class LifeCycle {

	@SuppressWarnings("restriction")
	@PostContextCreate
	public void postContextCreate(IEclipseContext context) {
		applyColourScheme(context);
		showTheWindowOnlyWhenItIsPainted(Display.getDefault());
		context.set(IEventLoopAdvisor.class, new EventLoopAdvisor(context));
	}

	/**
	 * Hands the stylesheet of the system's colour scheme to the e4 CSS engine. This runs before the window is
	 * built, so overriding {@code cssURI} here replaces the sheet the product declares
	 * ({@code applicationCSS}), the light one, with the dark sheet while the system asks for a dark
	 * appearance. Everything coloured in code reads its colours from the same sheet ({@code ThemeColors}),
	 * so both stay in step.
	 *
	 * @param context the application context
	 */
	private static void applyColourScheme(IEclipseContext context) {
		boolean dark = UiTheme.isDark();
		// Hand the two stylesheets to the colour reader right here. It could look them up itself
		// (Platform.getBundle), but this bundle is the one that contains them, so the values are available
		// from the first widget on, and a failed lookup cannot leave the application on the built-in
		// colours (the cause of "the panels are not dark on the first start").
		UiTheme.provideStylesheets();
		context.set(IWorkbench.CSS_URI_ARG, UiTheme.cssUri(dark));
		// The title bar and the other pieces the operating system draws itself. This has to happen before
		// the first shell is created, which is why it sits here and not in the part.
		UiTheme.applyPlatformDarkMode(Display.getDefault(), dark);
		// From here on every dialog that becomes visible and every widget that is created is styled, whoever
		// builds it. Installed at the earliest point that has a display, because a dialog can appear before
		// the window exists: the SOAP endpoint's "port already in use" warning is queued with asyncExec from
		// an activator and would otherwise win the race against the part (see ThemeApplier).
		ThemeApplier.installDialogStyling(Display.getDefault());
		BasicLogger.log("Colour scheme of the system is " + (dark ? "dark" : "light") + ", using "
				+ UiTheme.stylesheet(dark), LogLevel.DEBUG,
				new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
	}

	/** After this long the window is shown whatever happened, so it can never stay invisible. */
	static final int REVEAL_DEADLINE_MS = 400;

	/** An opaque window. SWT's alpha range is 0 (invisible) to 255. */
	private static final int OPAQUE = 255;

	/** Marks a shell that has been through this once, so a later appearance is not held back again. */
	private static final String SETTLED = "de.persosim.rcp.shownWhenPainted";

	/** Watches for the first paint of a held-back window. Installed when the hooks are installed. */
	private static Listener paintWatch;

	/**
	 * The windows currently held back. A set, not a counter, so holding one back twice or releasing it twice
	 * cannot break the bookkeeping (a {@code Shell} compares by identity). While it is empty the paint filter
	 * is off the display. Only touched on the user interface thread.
	 */
	private static final Set<Shell> heldBack = new HashSet<>();

	/**
	 * Shows a window of this application only once its content has been drawn, and gives it its own
	 * caption at the same time.
	 * <p>
	 * e4 makes the shell visible as soon as its widgets exist, and its content follows only afterwards:
	 * {@code Decorations.setVisible} ends in {@code OS.UpdateWindow}, a synchronous {@code WM_PAINT} to
	 * the shell alone, while its 488 child windows are painted when the event loop runs again.
	 * In a plain SWT program against the same win32 fragment, a shell with 300 widgets is
	 * painted 67 to 74 ms after {@code setVisible(true)}. Until then an empty window in the
	 * final size is visible. The launcher takes its splash down 66 to 89 ms after the window appears, so the
	 * paint and the splash removal coincide. Holding the window back for those few tens of milliseconds
	 * bridges the empty phase.
	 * <p>
	 * Two details matter:
	 * <ul>
	 * <li>How it hides. {@code setAlpha(0)} does not stop the window from
	 * painting (with alpha 0 the canvas is painted 67.5 ms after showing, cloaked 69.4 ms, plainly 74.0 ms),
	 * while a window moved off the screen is not painted at all. So the window gets ready while it is
	 * invisible.</li>
	 * <li>What it waits for. The trigger is the first real {@code SWT.Paint} of anything inside
	 * this window. Neither a timer nor the shell's update region works: the shell's region says nothing about
	 * the content, since its client area is covered by 488 child windows, each with a region of its own
	 * (polling it releases the window 161 ms late).</li>
	 * </ul>
	 * {@link #REVEAL_DEADLINE_MS} is the safety net: a window nobody can see would be far worse than a
	 * flash. A borderless popup (the own drop-downs) is left alone, and where alpha is not honoured the
	 * window simply stays opaque and the startup looks as without this hook.
	 *
	 * @param display the display the windows will be created on
	 */
	static void showTheWindowOnlyWhenItIsPainted(Display display) {
		paintWatch = event -> {
			if (event.widget instanceof Control painted && painted.getShell().getData(SETTLED) == null
					&& painted.getShell().getAlpha() != OPAQUE) {
				reveal(painted.getShell(), painted.getDisplay());
			}
		};
		display.addFilter(SWT.Show, event -> {
			if (event.widget instanceof Shell shell && (shell.getStyle() & SWT.NO_TRIM) == 0) {
				holdBackUntilPainted(shell);
			}
		});
		// The second trigger, and the only one that reaches the children. Decorations.setVisible ends in
		// OS.UpdateWindow, which sends a synchronous WM_PAINT to the shell alone, so the paint filter
		// above fires 1 to 5 ms after the window appears while the 488 child windows are still invalid.
		// An activation is the only moment at which that can be repaired before the event loop turns
		// again: paintEverythingNow paints the window and every child with RDW_ALLCHILDREN | RDW_UPDATENOW.
		// The activation does not come from the show itself (SWT shows a shell with SW_SHOWNOACTIVATE,
		// see Decorations.swFlags) but from Shell.open, which calls bringToTop before it and afterwards
		// lets the cross-thread WM_ACTIVATE through.
		display.addFilter(SWT.Activate, event -> {
			if (event.widget instanceof Shell shell && shell.getData(SETTLED) == null
					&& shell.getAlpha() != OPAQUE) {
				paintEverythingNow(shell);
				reveal(shell, shell.getDisplay());
			}
		});
	}

	/**
	 * Holds one window back until it is painted, and arms the deadline that releases it in any case.
	 * <p>
	 * The {@code SWT.Show} filter above calls this, and so does the part while the window is being
	 * rendered, because not every appearance sends a Show event. On the shipped build the
	 * window is {@code WS_VISIBLE} and not layered for one to two milliseconds about 350 to 400 ms before it
	 * is really shown, and the whole chain is our own:
	 * {@code WizardPart.createUI} -&gt; {@code UiTheme.apply} -&gt; {@code ThemeEngine.setTheme} -&gt;
	 * {@code CSSSWTEngineImpl.reapply()}, which wraps every shell in
	 * {@code setRedraw(false)}/{@code setRedraw(true)}. {@code WM_SETREDRAW} with {@code TRUE} makes
	 * {@code DefWindowProc} add {@code WS_VISIBLE} itself (Windows documents that, and SWT's own comment in
	 * {@code Control.setRedraw} says so), after which SWT takes the window off the screen again with a bare
	 * {@code ShowWindow(SW_HIDE)} and no event at all. So the earliest hook that can cover it is the part's
	 * own creation, before the stylesheet is applied, and therefore this is callable from outside. Calling it
	 * twice for the same shell costs nothing.
	 *
	 * @param shell the window to hold back. A {@code null}, disposed or already handled shell is ignored
	 */
	public static void holdBackUntilPainted(Shell shell) {
		if (paintWatch == null || shell == null || shell.isDisposed() || shell.getData(SETTLED) != null
				|| heldBack.contains(shell)) {
			return;
		}
		shell.setAlpha(0);
		if (shell.getAlpha() == OPAQUE) {
			// The platform does not make windows transparent, so there is nothing to hold back and the
			// startup is unchanged. On GTK that is the normal state of a display without a compositor,
			// e.g. a build server on Xvfb: Shell.setAlpha checks gdk_screen_is_composited first and does
			// nothing without it, and getAlpha always returns 255 (see the org.eclipse.swt.gtk.linux source).
			// Returning here keeps a paint filter that cannot help off the display until the deadline.
			return;
		}
		heldBack.add(shell);
		Display display = shell.getDisplay();
		if (heldBack.size() == 1) {
			// Only while something is held back: a filter on every paint of the application would be asked
			// for the shell of every widget that draws itself, for the whole session.
			display.addFilter(SWT.Paint, paintWatch);
		}
		// The display is passed in, not looked up later: a shell disposed before it was revealed cannot
		// be asked for it, and the paint filter has to be removed all the same.
		display.timerExec(REVEAL_DEADLINE_MS, () -> reveal(shell, display));
	}

	/**
	 * Paints the window and every widget in it now, not on the next turn of the event loop.
	 * <p>
	 * {@code RedrawWindow} with {@code RDW_UPDATENOW | RDW_ALLCHILDREN} does what SWT has no API for: a
	 * synchronous {@code WM_PAINT} to the window and to all its children. {@code Control.update()} only
	 * reaches the control itself, so it does not help for a window whose client area is covered by
	 * 488 child windows. Without forcing, a shell of that shape is painted 67 to 74 ms after
	 * {@code setVisible(true)} (in a plain SWT program).
	 *
	 * @param shell the window to paint
	 */
	@SuppressWarnings("java:S1166") // the step is optional, see the comment in the catch block
	private static void paintEverythingNow(Shell shell) {
		try {
			Class<?> os = Class.forName("org.eclipse.swt.internal.win32.OS");
			Class<?> rect = Class.forName("org.eclipse.swt.internal.win32.RECT");
			Method redrawWindow = os.getMethod("RedrawWindow", long.class, rect, long.class, int.class);
			long handle = Control.class.getField("handle").getLong(shell);
			// RDW_INVALIDATE | RDW_ERASE | RDW_ALLCHILDREN | RDW_UPDATENOW
			redrawWindow.invoke(null, handle, null, 0L, 0x0001 | 0x0004 | 0x0080 | 0x0100);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// Not Windows, or the internals are not on the classpath: the window is shown as it was, only
			// a few milliseconds less finished. Nothing here is worth an entry in the log at every start.
		}
	}

	/**
	 * Shows the window, whichever of the triggers gets here first, and colours its caption while it is
	 * still invisible.
	 *
	 * @param shell   the window being held back
	 * @param display the display it was held back on
	 */
	private static void reveal(Shell shell, Display display) {
		if (shell.isDisposed()) {
			// A window that went away before it was shown: the filter has to come off all the same.
			releasePaintFilter(shell, display);
			return;
		}
		if (shell.getData(SETTLED) != null) {
			return;
		}
		shell.setData(SETTLED, Boolean.TRUE);
		releasePaintFilter(shell, display);
		// The caption belongs to the window manager and is reached by no widget rule. Here it is in time
		// for the first frame anybody sees, and the window is already visible in Windows' sense, so
		// applyTitleBar does not refuse it. Left to the deferred styling passes it arrives about 60 ms
		// late, and the window shows the system's grey caption first.
		ThemeApplier.applyTitleBar(shell);
		shell.setAlpha(OPAQUE);
	}

	/**
	 * Removes the paint filter from the display once no window is held back.
	 *
	 * @param shell   the window that is released
	 * @param display the display the filter sits on
	 */
	private static void releasePaintFilter(Shell shell, Display display) {
		if (heldBack.remove(shell) && heldBack.isEmpty() && paintWatch != null && !display.isDisposed()) {
			display.removeFilter(SWT.Paint, paintWatch);
		}
	}

	/**
	 * Opens the window where the splash screen stood: centred on the primary monitor.
	 * <p>
	 * The launcher centres its splash there (on a shipped build the 256x256 splash window sits at 832,392 of a
	 * 1920x1040 primary monitor), while the model gives the window a size and no position, so e4 would place
	 * it in the upper left corner, at 234,234. For the ~50 ms in which both are on screen, two pictures would
	 * appear in two different places, and the splash would seem to flicker "as if it were shown twice".
	 * Centred, the window grows out of the splash.
	 * <p>
	 * Deciding the position here loses nothing: {@code -clearPersistedState} is in the product's launcher
	 * arguments, so the window never restores a remembered position anyway.
	 *
	 * @param application the application model, whose first window is the one that is shown
	 */
	@ProcessAdditions
	public void centreTheWindowWhereTheSplashWas(MApplication application) {
		if (application == null || application.getChildren().isEmpty()) {
			return;
		}
		MWindow window = application.getChildren().get(0);
		Point position = centredPosition(Display.getDefault().getPrimaryMonitor().getClientArea(),
				window.getWidth(), window.getHeight());
		if (position == null) {
			return;
		}
		window.setX(position.x);
		window.setY(position.y);
	}

	/**
	 * Where a window of the given size sits centred in the given area.
	 *
	 * @param area   the monitor's client area, not its bounds, so a task bar does not push the window
	 *               half off the screen
	 * @param width  the window's width from the model
	 * @param height the window's height from the model
	 * @return the top left corner, or {@code null} where the model names no size (then e4 decides) or the
	 *         window does not fit into the area anyway
	 */
	static Point centredPosition(Rectangle area, int width, int height) {
		if (area == null || width <= 0 || height <= 0) {
			return null;
		}
		if (width > area.width || height > area.height) {
			// A window larger than the screen would be centred *around* it, i.e. its title bar would end
			// up above the top edge and could not be grabbed. Leave it where it is.
			return null;
		}
		return new Point(area.x + (area.width - width) / 2, area.y + (area.height - height) / 2);
	}

	@SuppressWarnings("restriction")
	class EventLoopAdvisor implements IEventLoopAdvisor {
		EventLoopAdvisor(IEclipseContext appContext) {
			super();
		}

		@Override
		public void eventLoopIdle(final Display display) {
			display.sleep();
		}

		@Override
		public void eventLoopException(final Throwable exception) {
			BasicLogger.logException(getClass(), exception, LogLevel.ERROR);
		}
	}
}
