package de.persosim.rcp.wizard;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.core.di.annotations.Optional;
import org.eclipse.e4.ui.css.swt.theme.IThemeEngine;
import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.graphics.Image;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import org.eclipse.jface.dialogs.MessageDialog;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.simulator.log.ConsoleErrorLogger;
import de.persosim.simulator.log.StartupProblemCollector;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.rcp.LifeCycle;
import de.persosim.rcp.utils.ThemeWatcher;
import de.persosim.rcp.utils.UiTheme;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;

public class WizardPart {

    private final EPartService partService;
    /** The CSS engine; {@code null} when the application runs without one (then the scheme is not switched). */
    private final IThemeEngine themeEngine;
    private final UISynchronize sync;

    /** The application icon in all shipped sizes. The platform picks what it needs (HiDPI: the double size). */
    private static final int[] ICON_SIZES = { 16, 32, 48, 64, 128, 256 };

    /** How often the startup report looks whether anything new arrived, in milliseconds. */
    private static final int STARTUP_REPORT_INTERVAL = 400;

    /** How long nothing new must have arrived before the startup is taken to be over, in milliseconds. */
    private static final int STARTUP_REPORT_QUIET = 1200;

    /** After this the report is shown whatever else may still be coming, in milliseconds. */
    private static final int STARTUP_REPORT_DEADLINE = 8000;

    private static final String KEEP_CONSOLE_ERRORS = "de.persosim.consoleErrors";

    /** Shell icons, held so they can be disposed in {@link #dispose()} (SWT does not own images set on a Shell). */
    private Image[] shellImages = new Image[0];

    @Inject
    public WizardPart(EPartService partService, UISynchronize sync,
            @Optional IThemeEngine themeEngine) {
        this.partService = partService;
        this.sync = sync;
        this.themeEngine = themeEngine;
    }

    @PostConstruct
    public void createUI(Composite parent) {
        Display display = parent.getDisplay();

        // Before anything else, and before the stylesheet below: the window must not be seen unpainted.
        // LifeCycle's Show filter catches every ordinary appearance, but UiTheme.apply further down ends
        // in the CSS engine's reapply(), which wraps this shell in setRedraw(false)/setRedraw(true) - and
        // WM_SETREDRAW(TRUE) puts WS_VISIBLE back on, so the unpainted window is on the screen for one to
        // two milliseconds without any Show event being sent. Holding it back twice costs nothing.
        LifeCycle.holdBackUntilPainted(parent.getShell());

        parent.getDisplay().asyncExec(() -> {
            if (!parent.getShell().isDisposed()) {
                // Every size the bundle ships, so the platform (and a HiDPI/Retina display, which asks for
                // the double size) can pick the icon that fits and need not scale one up.
                shellImages = loadShellImages(display);
                if (shellImages.length > 0) {
                    parent.getShell().setImages(shellImages);
                }
            }
        });

        // The window itself, before anything is built: otherwise the first paint of the frame around the pages
        // is the platform's light default until the tree is styled below.
        if (!parent.getShell().isDisposed()) {
            parent.getShell().setBackground(ThemeColors.color(display, ThemeColors.Key.WINDOW));
            parent.setBackground(ThemeColors.color(display, ThemeColors.Key.WINDOW));
        }

        try {
            FontManager.loadFont(display);
        } catch (Exception e) {
            BasicLogger.logException(WizardPart.class, e, LogLevel.ERROR);
        }

        ProcessWizard wizard = new ProcessWizard(parent, partService, sync);

        // Light or dark, and stay with the system while the application runs: both stylesheets are registered
        // with the CSS engine, the one the system asks for is activated, and a change of the system setting
        // switches it plus the colours that are painted in code (header box, flow bar, log dialog).
        UiTheme.register(themeEngine);
        UiTheme.apply(themeEngine, UiTheme.isDark());
        if (themeEngine == null) {
            BasicLogger.log("No CSS theme engine available, so the stylesheet is applied by the application only",
                    LogLevel.WARN, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
        }
        // The stylesheet is applied by us as well: the CSS engine does not reach a JFace dialog, and in an
        // application that started with the other sheet it does not necessarily switch either. ThemeApplier
        // reads the very same sheet, so the CSS stays the only place a colour is configured.
        applyStylesheetToWindow(parent);
        // The only shell of the application that is not a dialog. The hooks that style every dialog and every
        // newly created widget are installed earlier, in LifeCycle, because a dialog can appear before this
        // part exists. Marking here is still in time: this runs while the window is being rendered, before its
        // own Show event.
        ThemeApplier.markApplicationWindow(parent.getShell());
        ThemeWatcher.install(display, () -> {
            // Run every step separately: one that fails (a widget that went away, a stylesheet that cannot be
            // read) must not keep the others from running, or the window is left half switched.
            step("drop the colours of the previous scheme", ThemeColors::reset);
            step("drop disposed graphics", () -> dropDisposedGraphics(display, "before"));
            // Before the theme is activated: the engine disposes the previous theme's fonts and then walks
            // every widget to style it again, comparing the font it finds. One of the just-disposed fonts
            // breaks the whole switch inside the engine. Removing them first is the only way to prevent
            // this. The fonts the application owns are marked and stay.
            step("release the engine's fonts", () -> {
                int released = 0;
                for (Shell shell : display.getShells()) {
                    released += ThemeApplier.releaseEngineFonts(shell);
                }
                BasicLogger.log("Released " + released + " stylesheet font(s) before switching the colour scheme",
                        LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
            });
            step("activate the theme", () -> UiTheme.apply(themeEngine, UiTheme.isDark()));
            // Again, and this one is the important pass: activating the theme is where the CSS engine
            // disposes the fonts of the *previous* theme, and a widget still carrying one takes the next
            // layout down with "Graphic is disposed" (the engine compares every widget's font while it
            // skins). Cleaning up before the activation cannot see those yet.
            step("drop the graphics the theme switch disposed", () -> dropDisposedGraphics(display, "after"));
            // The platform parts (title bar, scrollbars) follow as well.
            step("apply the platform dark mode", () -> UiTheme.applyPlatformDarkMode(display, UiTheme.isDark()));
            // Every open window, not just the main one: the log and the About dialog follow as well.
            for (Shell shell : display.getShells()) {
                step("style " + shell, () -> {
                    ThemeApplier.apply(shell);
                    // The native controls too (fields, combos, check boxes, scroll bars): their theme is
                    // chosen when they are created, so without this they keep the previous scheme's look,
                    // such as black fields in a light window after switching back to the light scheme.
                    UiTheme.applyPlatformControlTheme(shell, UiTheme.isDark());
                    shell.redraw();
                });
            }
            step("refresh the wizard's own colours", wizard::refreshThemeColours);
            step("relayout", () -> refreshLayout(parent));
        });

        Font font = FontManager.getFont();
        if (font != null && !font.isDisposed()) {
            FontManager.applyFontRecursively(parent, font);
        }

        refreshLayout(parent);

        // The startup is over: from here on the log window is open (or can be opened) and holds everything,
        // so the console output of problems is switched off again.
        display.asyncExec(() -> {
            if (Boolean.getBoolean(KEEP_CONSOLE_ERRORS)) {
                // Deliberate exception, for a session that is watched from a terminal (a headless test run, a
                // remote display): problems keep going to the console as well.
                BasicLogger.log("Startup is over; -D" + KEEP_CONSOLE_ERRORS
                        + "=true keeps problems on the console.", LogLevel.DEBUG,
                        new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
            }
            else {
                BasicLogger.log("Startup is over, further messages go to the PersoSim log only.", LogLevel.DEBUG,
                        new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
                ConsoleErrorLogger.uninstall();
            }
            // Report whatever went wrong on the way here, once and in one place. See scheduleStartupReport.
            scheduleStartupReport(parent, 0);
        });
    }

    /**
     * Waits for the startup to go quiet and then reports its problems.
     * <p>
     * Some problems arrive only after the window is up: a bundle that starts late (the socket adapter
     * running into its occupied port) logs its failure while the window is already being shown, and a report
     * taken at that moment would miss it. This checks every {@value #STARTUP_REPORT_INTERVAL} ms and reports
     * once nothing new has arrived for {@value #STARTUP_REPORT_QUIET} ms, at the latest after
     * {@value #STARTUP_REPORT_DEADLINE} ms.
     *
     * @param parent  the part's composite, for the dialog's parent shell
     * @param waitedSoFar how long has been waited already, in milliseconds
     */
    private static void scheduleStartupReport(Composite parent, int waitedSoFar) {
        if (parent.isDisposed()) {
            return;
        }
        if (startupReportIsDue(StartupProblemCollector.millisSinceLastProblem(), waitedSoFar)) {
            reportStartupProblems(parent);
            return;
        }
        parent.getDisplay().timerExec(STARTUP_REPORT_INTERVAL,
                () -> scheduleStartupReport(parent, waitedSoFar + STARTUP_REPORT_INTERVAL));
    }

    /**
     * The rule behind {@link #scheduleStartupReport(Composite, int)}, without widgets so it can be tested.
     *
     * @param millisSinceLastProblem how long ago the last problem was logged; {@link Long#MAX_VALUE} if there
     *                               was none at all
     * @param waitedSoFar            how long has been waited already, in milliseconds
     * @return whether the report is due now: nothing new for {@value #STARTUP_REPORT_QUIET} ms, or the
     *         deadline of {@value #STARTUP_REPORT_DEADLINE} ms reached. A startup without a single problem is
     *         due immediately, since there is nothing to wait for and nothing to show.
     */
    static boolean startupReportIsDue(long millisSinceLastProblem, int waitedSoFar) {
        return millisSinceLastProblem >= STARTUP_REPORT_QUIET || waitedSoFar >= STARTUP_REPORT_DEADLINE;
    }

    private static void reportStartupProblems(Composite parent) {
        List<StartupProblemCollector.Problem> problems = StartupProblemCollector.uninstall();
        LogLevel worst = StartupProblemCollector.worstLevel(problems);
        if (problems.isEmpty() || worst == null || parent.isDisposed()) {
            return;
        }
        BasicLogger.log("Reporting " + problems.size() + " problem(s) of the startup phase, worst level "
                + worst, LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
        // The title says how bad it is, the list says what happened: one bullet per problem, each wrapping in
        // its own column, so the lines of one entry line up (see ThemedMessageDialog.openList).
        List<String> entries = StartupProblemCollector.entries(problems);
        if (worst == LogLevel.WARN) {
            ThemedMessageDialog.openList(parent.getShell(), "Warnings during startup", entries,
                    MessageDialog.WARNING);
        }
        else {
            ThemedMessageDialog.openList(parent.getShell(), "Problems during startup", entries,
                    MessageDialog.ERROR);
        }
    }

    /**
     * Resets every widget of every window to its inherited font and colours where the current one has been
     * disposed. The CSS engine compares both while it skins, and a disposed one aborts the switch.
     *
     * @param display the display whose windows are walked
     * @param when    whether this runs before or after activating the theme, for the log message
     */
    private static void dropDisposedGraphics(Display display, String when) {
        int stale = 0;
        for (Shell shell : display.getShells()) {
            stale += ThemeApplier.dropDisposedGraphics(shell);
        }
        if (stale > 0) {
            // Worth logging: it means a font or colour was freed while a widget still held it, i.e. an
            // ownership bug somewhere. The switch itself carries on.
            BasicLogger.log("Dropped " + stale + " disposed font/colour reference(s) " + when
                    + " switching the colour scheme", LogLevel.INFO,
                    new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
        }
    }

    /**
     * Runs one step of the colour-scheme switch, logging a failure so it does not abort the rest.
     *
     * @param what   what the step does, for the log message
     * @param action the step
     */
    private static void step(String what, Runnable action) {
        try {
            action.run();
        }
        catch (RuntimeException e) {
            BasicLogger.logException("colour scheme change: could not " + what, e, LogLevel.WARN);
        }
    }

    /**
     * Applies the stylesheet to the window.
     *
     * @param parent the part's composite
     */
    private static void applyStylesheetToWindow(Composite parent) {
        // Three passes, see ThemeApplier.applyDeferred: the CSS engine styles from the sheet the product
        // declares, and that pass lands after the first one here.
        ThemeApplier.applyDeferred(parent.getShell());
    }

    /**
     * @param display the display the images belong to
     * @return the application icon in every size the bundle ships, smallest first
     */
    private static Image[] loadShellImages(Display display) {
        List<Image> images = new ArrayList<>();
        for (int size : ICON_SIZES) {
            try (InputStream in = WizardPart.class.getResourceAsStream("/icons/persosim" + size + ".png")) {
                if (in != null) {
                    images.add(new Image(display, in));
                }
            } catch (IOException e) {
                BasicLogger.logException("cannot load the application icon of size " + size, e, LogLevel.WARN);
            }
        }
        return images.toArray(new Image[0]);
    }

    @PreDestroy
    public void dispose() {
        for (Image image : shellImages) {
            if (image != null && !image.isDisposed()) {
                image.dispose();
            }
        }
        shellImages = new Image[0];
        FontManager.dispose();
    }

    private void refreshLayout(Composite parent) {
        if (parent == null || parent.isDisposed()) {
            return;
        }

        sync.asyncExec(() -> {
            if (parent.isDisposed()) {
                return;
            }

            parent.layout(true, true);
            parent.redraw();
            parent.update();

            if (parent.getParent() != null && !parent.getParent().isDisposed()) {
                parent.getParent().layout(true, true);
                parent.getParent().redraw();
                parent.getParent().update();
            }
        });
    }
}