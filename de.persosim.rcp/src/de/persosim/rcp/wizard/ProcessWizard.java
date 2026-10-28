package de.persosim.rcp.wizard;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.model.application.ui.basic.MPart;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Layout;
import org.eclipse.swt.widgets.Shell;

import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.driver.connector.ui.theme.ThemedMessageDialog;
import de.persosim.driver.connector.ui.theme.ThemeColors;
import de.persosim.driver.connector.ui.parts.ReaderPart;
import de.persosim.rcp.dialogs.AboutDialog;
import de.persosim.simulator.preferences.PersoSimPreferenceManager;
import de.persosim.rcp.utils.PreferencesHelper;
import de.persosim.simulator.PersoSim;
import de.persosim.simulator.checkers.FieldCheckResult.State;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.PersonalizationFactory;
import de.persosim.simulator.preferences.PreferenceConstants;
import de.persosim.simulator.preferences.PreferenceConstants.ReaderType;
import jakarta.inject.Inject;

public class ProcessWizard {

	private static final String SIMULATION_STOPPED = "Simulation stopped";
	private static final String START_SIMULATION = "Start Simulation";
	private static final String STOP_SIMULATION = "Stop Simulation";

	public static final String NO_PROFILE_SELECTED = "<No profile selected>";

	/** Index of the "Profile Selection" page within {@link #pages}. */
	private static final int PROFILE_SELECTION_PAGE_INDEX = 0;

	/** Index of the "Technology Selection" page within {@link #pages}. */
	private static final int TECHNOLOGY_SELECTION_PAGE_INDEX = 1;

	/** Index of the "Simulation" page within {@link #pages}. */
	private static final int SIMULATION_PAGE_INDEX = 2;

	public static final String ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME = "org.eclipse.e4.ui.css.CssClassName";

	/**
	 * Width of the left area on the Profile Selection and Simulation pages, and the gap between it and
	 * the "Retrieved Data" panel right of it. Shared by both pages so the panel sits at the same x and
	 * does not jump when switching pages.
	 */
	public static final int LEFT_AREA_WIDTH = 300;
	public static final int LEFT_AREA_SPACING = 10;

	/**
	 * Minimum size of the right area on all three pages ("Retrieved Data" on Profile Selection and
	 * Simulation, the technology configuration on Technology Selection). The area grabs the remaining
	 * width and height, so it stretches to the bottom of the page. These values are only the floor.
	 */
	public static final int RIGHT_AREA_MIN_WIDTH = 560;
	public static final int RIGHT_AREA_MIN_HEIGHT = 350;

	/**
	 * Margins around a page's content, added to {@link #EDGE_GAP}. The width is 0, so the left and right
	 * areas end up flush with both grey boxes (which are equally wide, see {@link #HEADER_BOX_INSET}). The
	 * title and the buttons are inset by {@link #EDGE_GAP} inside/above them. The height is at the same
	 * time the gap to the header above and to the button bar below.
	 */
	// 4, so the gap "grey header box -> page content" (0 + verticalSpacing 2 + this) is exactly the same
	// as "buttons -> grey flow bar" (bar margin 4 + verticalSpacing 2).
	public static final int PAGE_MARGIN_HEIGHT = 4;
	public static final int PAGE_MARGIN_WIDTH = 0;

	/**
	 * The one horizontal gap used at the window edges: it insets both grey boxes (header box on top, flow
	 * bar at the bottom) from the window, and by the same amount the page title and the "Info"/wizard
	 * buttons from those boxes' edges.
	 */
	private static final int EDGE_GAP = 5;
	/** Additional inset of the grey header box; 0, so it is exactly as wide as the flow bar below. */
	private static final int HEADER_BOX_INSET = 0;

	private final Composite parent;
	private final Composite[] pages;

	private final String[] selectionTitles = { "Profile Selection", "Technology Selection", "Simulation" };
	private final String[] nodeTexts = { "Profile", "Technology", "Simulation" };

	/** Prefixes of the flow-bar labels below the first and the middle dot. */
	/** Space kept between two flow-bar labels, so their texts cannot touch. */
	private static final int FLOW_LABEL_GAP = 16;
	/** Key under which a flow-bar label keeps its unshortened text. See {@link #setFlowLabelText}. */
	private static final String FLOW_LABEL_FULL_TEXT = "de.persosim.rcp.flowLabel.fullText";

	private static final String PROFILE_LABEL_PREFIX = "Profile: ";
	private static final String TECHNOLOGY_LABEL_PREFIX = "Technology: ";

	/** The selected profile file name, without the flow-bar label prefix. */
	private String selectedProfileName;
	/** The class of the selected profile, shown next to its file name; {@code null} while none is known. */
	/** The id of the selected profile, as the flow bar and the Retrieved Data header name it. */
	private String selectedProfileId;

	private int currentIndex = 0;

	private final Composite pageContainer;
	private final StackLayout stackLayout;
	private final Label selectionLabel;

	private final Composite flowDiagramComposite;
	private final Label[] flowLabels = new Label[3];

	private final Composite wizardBar;
	private final Button btnBack;
	private final Button btnLogging;
	private final Button btnStartSimulation;
	/**
	 * Holds the Start/Stop button. It also carries the button's reasons for being greyed out: on Windows a
	 * disabled control receives no mouse events (they go to its parent, as SWT's own comment in
	 * {@code Shell.WM_SETCURSOR} says), so the tooltip of a greyed-out button would never appear there.
	 */
	private final Composite startStopContainer;
	/** Whether the Profile Selection page reports a selected profile, which decides whether starting is possible. */
	private boolean profileReadyToStart = true;
	/** Whether the selected profile has changes that are not saved yet ("Done" not pressed). */
	private boolean profileHasUnsavedChanges;
	/**
	 * Whether the reader currently waits for a password (PIN/CAN/PUK) to be entered and confirmed with
	 * OK on the Simulation page. While it does, the password field and the simulation step of the flow
	 * bar are highlighted yellow.
	 */
	private boolean passwordRequestPending;

	/**
	 * Most severe check state of the technology configuration shown on the Technology Selection page.
	 * Anything but {@link State#OK} blocks the start and colours the technology step of the flow bar.
	 */
	private State technologyConfigState = State.OK;

	/**
	 * Whether the last technology check failed, i.e. something outside the configuration itself (a
	 * missing driver, an occupied port, no paired device) prevents the simulation from running. Marks
	 * the technology step of the flow bar exactly like an invalid configuration value.
	 */
	private boolean technologyCheckFailed;
	private final Button btnNext;

	/** Indeterminate progress shown above the Start/Stop button while (de)starting. */
	private IndeterminateProgressBar startStopProgress;

	private Color activeBlue;
	/**
	 * Background of the header box and the flow bar at the bottom, and of the log dialog, which is handed
	 * this colour. The same colour as the panels, so header, footer and content look uniform.
	 */
	private Color panelBackgroundHeaderAndFooter;
	/** The text colour of the active stylesheet: black on the light sheet, near-white on the dark one. */
	private Color themeText;
	/** The header box, re-coloured when the system's colour scheme changes. */
	private Composite headerPanel;
	/** The box behind the flow bar, re-coloured when the system's colour scheme changes. */
	private Composite flowPanel;

	private Canvas flowCanvas;

	private static final int RADIUS_NORMAL = 8;
	private static final int RADIUS_ACTIVE = 12;
	private static final int LINE_Y = 15;

	private EPartService partService;
	private final UISynchronize sync;
	private PersoSimLogDialog persoSimLogDialog;
	private ProfileSelection profileSelection;
	private TechnologySelection technologySelection;
	private Simulation simulation;

	/** Whether a (valid) profile is currently selected/loaded. */
	private boolean profileSelected;

	@Inject
	public ProcessWizard(Composite parent, EPartService partService, UISynchronize sync) {
		this.parent = parent;
		this.partService = partService;
		this.sync = sync;

		GridLayout wizardLayout = new GridLayout(1, false);
		// Insets both grey boxes from the window edge. Every x below adds to this base.
		wizardLayout.marginWidth = EDGE_GAP;
		wizardLayout.verticalSpacing = 2;
		parent.setLayout(wizardLayout);

		Shell parentShell = parent.getShell();

		// The accent of the active stylesheet (light or dark), same source as the panel colour below.
		activeBlue = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.ACCENT);
		themeText = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.TEXT);
		// The colour of the header row and the footer flow bar, read from the sheet itself: the CSS engine
		// styles neither, so they are coloured here, but the value is written only once, in the stylesheet,
		// and the system's colour scheme selects the sheet (see ThemeColors / UiTheme). It is a step
		// darker than a panel, which sets both rows off against the pages.
		panelBackgroundHeaderAndFooter = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.HEADER_FOOTER);

		parent.addDisposeListener(e -> {
			// On window close cleanly end the running simulation and the active
			// technology so no comm thread/socket is left running. Best-effort: the UI
			// is being torn down, so never let an exception escape the dispose handler.
			try {
				getReaderPart().stopActiveComm();
			} catch (Exception ex) {
				BasicLogger.logException(getClass(), ex);
			}
			// activeBlue, themeText and the panel colour come from ThemeColors and are disposed with the
			// display, not here.

		});

		// Holder without margins of its own. It only insets the grey box horizontally.
		Composite headerComposite = new Composite(parent, SWT.NONE);
		headerComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout headerHolderLayout = new GridLayout(1, false);
		headerHolderLayout.marginWidth = HEADER_BOX_INSET;
		headerHolderLayout.marginHeight = 0;
		headerHolderLayout.verticalSpacing = 0;
		headerComposite.setLayout(headerHolderLayout);

		// The grey box behind the page title and the "Info" button, matching the flow bar at the bottom.
		// Its own margins keep the title where it was, so the spacing above does not change. The box
		// takes over the former bottom margin, which shrinks the gap to the page content below.
		// A row class of its own, so the stylesheet reaches it by element name and the theme paints it a
		// step darker than the panels (see WizardHeaderRow).
		headerPanel = new WizardHeaderRow(headerComposite, SWT.NONE);
		headerPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		headerPanel.setBackground(panelBackgroundHeaderAndFooter);

		GridLayout headerLayout = new GridLayout(2, false);
		// Title and "Info" are inset from the box edges by the same gap the box has to the window.
		headerLayout.marginWidth = EDGE_GAP;
		headerLayout.marginHeight = 8;
		headerLayout.verticalSpacing = 10;
		headerPanel.setLayout(headerLayout);

		selectionLabel = new Label(headerPanel, SWT.NONE);
		selectionLabel.setText(selectionTitles[currentIndex]);
		selectionLabel.setToolTipText(selectionTitles[currentIndex]);
		GridData labelData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		selectionLabel.setLayoutData(labelData);
		selectionLabel.setData(ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerSite");
		selectionLabel.setBackground(panelBackgroundHeaderAndFooter);
		selectionLabel.setForeground(themeText);

		Button btnInfo = new Button(headerPanel, SWT.PUSH);
		btnInfo.setText("Info");
		btnInfo.setToolTipText("Open information dialog.");
		GridData buttonData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
		btnInfo.setLayoutData(buttonData);

		btnInfo.addListener(SWT.Selection, e -> {
			AboutDialog aboutDialog = new AboutDialog(parentShell);
			aboutDialog.open();
		});

		pageContainer = new Composite(parent, SWT.NONE);
		pageContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		stackLayout = new StackLayout();
		pageContainer.setLayout(stackLayout);

		profileSelection = new ProfileSelection(pageContainer, SWT.NONE, this);
		technologySelection = new TechnologySelection(pageContainer, SWT.NONE, this);
		simulation = new Simulation(pageContainer, SWT.NONE, this);
		pages = new Composite[] { profileSelection, technologySelection, simulation };

		currentIndex = 0;
		stackLayout.topControl = pages[currentIndex];
		pageContainer.layout(true, true);

		wizardBar = new Composite(parent, SWT.NONE);
		wizardBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout barLayout = new GridLayout(2, false);
		// Same inset as the title/"Info" inside the grey box above, so "Next" ends flush with "Info".
		barLayout.marginWidth = EDGE_GAP;
		barLayout.marginHeight = 4;
		barLayout.horizontalSpacing = 10;
		wizardBar.setLayout(barLayout);

		Composite spacer = new Composite(wizardBar, SWT.NONE);
		GridData spacerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		spacerData.minimumWidth = 30;
		// An empty Composite is 64x64 by default. Without this the whole button bar would be that tall.
		spacerData.heightHint = 0;
		spacer.setLayoutData(spacerData);

		Composite rightGroup = new Composite(wizardBar, SWT.NONE);
		rightGroup.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));

		GridLayout rightGroupLayout = new GridLayout(4, false);
		rightGroupLayout.horizontalSpacing = 10;
		rightGroupLayout.marginWidth = 0;
		rightGroup.setLayout(rightGroupLayout);

		btnBack = new Button(rightGroup, SWT.PUSH);
		btnBack.setText("Previous");
		btnBack.setToolTipText("Go to the previous wizard page.");
		btnBack.setLayoutData(new GridData(SWT.BEGINNING, SWT.CENTER, false, false));

		btnLogging = new Button(rightGroup, SWT.PUSH);
		btnLogging.setText("Logging");
		btnLogging.setToolTipText("Open the logging dialog.");

		// Start/Stop button with an indeterminate progress bar stacked on top of it,
		// shown only while the simulation is actually starting/stopping.
		startStopContainer = new Composite(rightGroup, SWT.NONE);
		GridLayout startStopLayout = new GridLayout(1, false);
		startStopLayout.marginWidth = 0;
		startStopLayout.marginHeight = 0;
		startStopLayout.verticalSpacing = 2;
		startStopContainer.setLayout(startStopLayout);

		startStopProgress = new IndeterminateProgressBar(startStopContainer, activeBlue);
		GridData progressData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		progressData.heightHint = 8;
		progressData.exclude = true; // not laid out / hidden until busy
		startStopProgress.setLayoutData(progressData);
		startStopProgress.setVisible(false);

		btnStartSimulation = new Button(startStopContainer, SWT.PUSH);
		btnStartSimulation.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		btnStartSimulation.setText(START_SIMULATION);
		btnStartSimulation.setToolTipText(START_SIMULATION);

		btnNext = new Button(rightGroup, SWT.PUSH);
		btnNext.setText("Next");
		btnNext.setToolTipText("Go to the next wizard page.");

		updateBackNextVisibility();

		flowDiagramComposite = new Composite(parent, SWT.NONE);
		flowDiagramComposite.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		GridLayout flowLayout = new GridLayout(1, false);
		flowLayout.marginWidth = 0;
		flowLayout.marginHeight = 0;
		flowLayout.verticalSpacing = 0;
		flowDiagramComposite.setLayout(flowLayout);

		// A bar class of its own, for the same reason as the header row (see WizardFlowBar).
		flowPanel = new WizardFlowBar(flowDiagramComposite, SWT.NONE);
		flowPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		flowPanel.setBackground(panelBackgroundHeaderAndFooter);

		GridLayout flowPanelLayout = new GridLayout(1, false);
		flowPanelLayout.marginWidth = 0;
		flowPanelLayout.marginHeight = 8;
		flowPanelLayout.verticalSpacing = 0;
		flowPanel.setLayout(flowPanelLayout);

		flowCanvas = new Canvas(flowPanel, SWT.NONE);
		GridData canvasData = new GridData(SWT.FILL, SWT.TOP, true, false);
		canvasData.heightHint = 32;
		flowCanvas.setLayoutData(canvasData);
		flowCanvas.setBackground(flowPanel.getBackground());

		Composite labelsRow = new Composite(flowPanel, SWT.NONE);
		labelsRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		labelsRow.setBackground(flowPanel.getBackground());
		// Each label is centred under its dot (not spread over equal thirds), so it stays aligned with
		// the dots the canvas paints. Both use dotCenters().
		labelsRow.setLayout(new DotCenteredLayout());

		for (int i = 0; i < 3; i++) {
			Label lbl = new Label(labelsRow, SWT.CENTER);
			setFlowLabelText(lbl, nodeTexts[i]);
			lbl.setBackground(flowPanel.getBackground());
			lbl.setForeground(themeText);
			flowLabels[i] = lbl;
		}

		addPaintListener();

		flowCanvas.addListener(SWT.MouseDown, e -> {
			int dotIndex = dotIndexAt(e.x, e.y);
			if (dotIndex >= 0) {
				navigateToPage(dotIndex, parentShell);
			}
		});
		flowCanvas.addListener(SWT.MouseMove, e -> {
			int dotIndex = dotIndexAt(e.x, e.y);
			flowCanvas.setCursor(
					flowCanvas.getDisplay().getSystemCursor(dotIndex >= 0 ? SWT.CURSOR_HAND : SWT.CURSOR_ARROW));
		});

		btnBack.addListener(SWT.Selection, e -> backWithSimulationGuard(parentShell));
		btnNext.addListener(SWT.Selection, e -> next());

		btnLogging.addListener(SWT.Selection, e -> openLogDialog(parentShell));

		setSimulation(SIMULATION_STOPPED);
		btnStartSimulation.addListener(SWT.Selection, e -> {
			if (isSimulationRunning()) {
				runWithProgress("Stopping…", this::stopSimulation);
			} else {
				runWithProgress("Starting…", this::startSimulation);
			}
		});

		parentShell.setMinimumSize(parentShell.getSize());
		parent.layout(true, true);

		profileSelection.init();
		technologySelection.init();
	}

	/**
	 * Opens the log window, or raises the one that is already open. The log is an independent top-level
	 * window (see {@link PersoSimLogDialog#getParentShell()}), so it may sit behind the application
	 * window. In that case the Logging button brings it back to the front. A closed dialog leaves
	 * {@code getShell() == null} behind, hence the null check.
	 */
	private void openLogDialog(Shell parentShell) {
		Shell logShell = persoSimLogDialog == null ? null : persoSimLogDialog.getShell();
		if (logShell != null && !logShell.isDisposed()) {
			logShell.setMinimized(false);
			logShell.setActive();
			return;
		}
		// The log window is a panel, not a header row: it keeps the panel colour.
		persoSimLogDialog = new PersoSimLogDialog(parentShell, sync,
				ThemeColors.color(parentShell.getDisplay(), ThemeColors.Key.PANEL));
		persoSimLogDialog.open();
	}

	/**
	 * @param width the width of the flow bar
	 * @return the x centres of the three flow dots. This is the single source of truth for painting them,
	 *         for hit-testing them and for centring their labels
	 */
	/**
	 * Sets what a flow-bar label says. The text is kept unshortened as the label's data and as its
	 * tooltip. The displayed text may be shortened by the layout to the width the label got, so a
	 * long profile file name cannot run into the next step's text.
	 *
	 * @param label the flow-bar label
	 * @param text  the full text of that step
	 */
	private static void setFlowLabelText(Label label, String text) {
		label.setData(FLOW_LABEL_FULL_TEXT, text);
		label.setToolTipText(text);
		label.setText(text);
	}

	private static int[] dotCenters(int width) {
		return new int[] { width / 8, width / 2, width * 7 / 8 };
	}

	/**
	 * Shares a row's width among labels that each want a width of their own: each label that fits into an
	 * equal share gets the width it needs, and what those leave over is shared among the rest,
	 * repeatedly. So a long text may use the room its short neighbours do not need, and only what still
	 * does not fit is cut back. Without a limit a long text runs into its neighbour (a profile file name
	 * such as {@code nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso} is long enough for that).
	 *
	 * @param want the width each label would like
	 * @param free the width available to all of them together, gaps already deducted
	 * @return what each label may occupy. No label gets more than it wanted, and the sum is never more
	 *         than {@code free}
	 */
	static int[] shareWidths(int[] want, int free) {
		int[] allowed = new int[want.length];
		boolean[] settled = new boolean[want.length];
		int open = want.length;
		int rest = Math.max(0, free);

		while (open > 0) {
			int each = rest / open;
			boolean anySettled = false;
			for (int i = 0; i < want.length; i++) {
				if (!settled[i] && want[i] <= each) {
					allowed[i] = want[i];
					settled[i] = true;
					rest -= want[i];
					open--;
					anySettled = true;
				}
			}
			if (anySettled) {
				continue;
			}
			// All remaining labels exceed an equal share, so they are cut back and share what is left. The
			// division remainder goes to the first of them, so the full width is used.
			int share = open == 0 ? 0 : rest / open;
			int remainder = open == 0 ? 0 : rest % open;
			for (int i = 0; i < want.length; i++) {
				if (!settled[i]) {
					allowed[i] = share + (remainder > 0 ? 1 : 0);
					if (remainder > 0) {
						remainder--;
					}
					settled[i] = true;
				}
			}
			break;
		}
		return allowed;
	}

	/**
	 * Layout for the flow-bar label row: places each child centred under its dot (see
	 * {@link #dotCenters(int)}), but never lets two of them touch: each label is limited to the width
	 * {@link #shareWidths(int[], int)} grants it, and its text is shortened to that width.
	 */
	static class DotCenteredLayout extends Layout {

		@Override
		protected Point computeSize(Composite composite, int wHint, int hHint, boolean flushCache) {
			int width = 0;
			int height = 0;
			for (Control child : composite.getChildren()) {
				Point size = child.computeSize(SWT.DEFAULT, SWT.DEFAULT, flushCache);
				width += size.x;
				height = Math.max(height, size.y);
			}
			return new Point(wHint == SWT.DEFAULT ? width : wHint, hHint == SWT.DEFAULT ? height : hHint);
		}

		@Override
		protected void layout(Composite composite, boolean flushCache) {
			int width = composite.getClientArea().width;
			Control[] children = composite.getChildren();
			int[] centers = dotCenters(width);
			int count = Math.min(children.length, centers.length);
			if (count == 0 || width <= 0) {
				return;
			}

			int[] want = new int[count];
			int height = 0;
			for (int i = 0; i < count; i++) {
				Point size = children[i].computeSize(SWT.DEFAULT, SWT.DEFAULT, flushCache);
				want[i] = size.x;
				height = Math.max(height, size.y);
			}
			int[] allowed = shareWidths(want, width - (count - 1) * FLOW_LABEL_GAP);

			int previousRight = Integer.MIN_VALUE;
			for (int i = 0; i < count; i++) {
				int w = allowed[i];
				// Room the labels still to come need, so this one cannot push them out of the row.
				int roomAfter = 0;
				for (int j = i + 1; j < count; j++) {
					roomAfter += allowed[j] + FLOW_LABEL_GAP;
				}
				int minX = i == 0 ? 0 : previousRight + FLOW_LABEL_GAP;
				int maxX = Math.max(minX, width - roomAfter - w);
				int x = Math.max(minX, Math.min(centers[i] - w / 2, maxX));

				if (children[i] instanceof Label label) {
					Object full = label.getData(FLOW_LABEL_FULL_TEXT);
					LabelTexts.showShortened(label, full instanceof String s ? s : label.getText(), w);
				}
				children[i].setBounds(x, 0, w, height);
				previousRight = x + w;
			}
		}
	}

	private void addPaintListener() {
		flowCanvas.addPaintListener(e -> {
			int width = flowCanvas.getClientArea().width;
			int[] xs = dotCenters(width);

			var display = flowCanvas.getDisplay();
			// Fetched per paint, not held: the colours belong to ThemeColors and change with the colour scheme,
			// and a reference kept across a scheme switch would draw the previous scheme (or, if anything freed
			// it, fail with "Argument not valid").
			Color accent = ThemeColors.color(display, ThemeColors.Key.ACCENT);
			Color black = ThemeColors.color(display, ThemeColors.Key.TEXT);

			e.gc.setAntialias(SWT.ON);
			e.gc.setLineWidth(2);

			for (int i = 0; i < xs.length - 1; i++) {
				if (i < currentIndex) {
					e.gc.setForeground(accent);
				} else {
					e.gc.setForeground(black);
				}
				e.gc.drawLine(xs[i], LINE_Y, xs[i + 1], LINE_Y);
			}

			for (int i = 0; i < 3; i++) {
				int r = (i == currentIndex) ? RADIUS_ACTIVE : RADIUS_NORMAL;

				Color markColor = stepMarkColor(i);
				if (markColor != null) {
					// A problem the user must fix outweighs the active-step highlight.
					e.gc.setBackground(markColor);
				} else if (i == currentIndex) {
					e.gc.setBackground(accent);
				} else {
					e.gc.setBackground(black);
				}

				e.gc.fillOval(xs[i] - r, LINE_Y - r, 2 * r, 2 * r);
			}
		});
	}

	private void switchPage(int index) {
		if (index < 0 || index >= pages.length) {
			return;
		}

		// Keep the Simulation page's Retrieved Data in sync with the profile the Profile Selection page
		// shows, including edits made there, since both pages show the same personalization object. The
		// data are therefore read again every time this page is opened, not only when another profile was
		// selected. That is safe at any time: the simulator is handed a deep copy (copyForSimulator), so
		// the wizard's own personalization stays in the personalization phase and fully readable even
		// while the simulation runs.
		if (index == SIMULATION_PAGE_INDEX) {
			simulation.invalidateDisplayedData();
			simulation.refreshCredentials();
		}

		currentIndex = index;
		stackLayout.topControl = pages[index];
		// The page is styled again: parts of it are built after the window was (the technology's
		// configuration panel, a profile's sections), and those widgets never saw the first pass.
		ThemeApplier.apply(pages[index]);
		selectionLabel.setText(selectionTitles[index]);
		selectionLabel.setToolTipText(selectionTitles[index]);
		parent.layout(true, true);
		pageContainer.layout(true, true);
		updateBackNextVisibility();

		if (flowCanvas != null && !flowCanvas.isDisposed()) {
			flowCanvas.redraw();
		}
	}

	public void next() {
		if (currentIndex < pages.length - 1) {
			switchPage(currentIndex + 1);
		}
	}

	public void back() {
		if (currentIndex > 0) {
			switchPage(currentIndex - 1);
		}
	}

	/**
	 * Handles the "Previous" button via the shared, simulation-aware navigation.
	 */
	private void backWithSimulationGuard(Shell shell) {
		navigateToPage(currentIndex - 1, shell);
	}

	/**
	 * Navigates to the page with the given index (used by "Previous" and by
	 * clicking a flow-diagram dot). When this means leaving the Simulation page
	 * while a simulation is running, the user is first asked to confirm: OK stops
	 * the simulation and navigates, Cancel keeps the current page with the running
	 * simulation untouched.
	 */
	private void navigateToPage(int targetIndex, Shell shell) {
		if (targetIndex < 0 || targetIndex >= pages.length || targetIndex == currentIndex) {
			return;
		}

		if (isSimulationRunning() && currentIndex == SIMULATION_PAGE_INDEX && targetIndex != SIMULATION_PAGE_INDEX) {
			MessageDialog dialog = new ThemedMessageDialog(shell, STOP_SIMULATION,
					"Leaving this page will stop the running simulation.\n\nDo you want to continue?",
					MessageDialog.WARNING, new String[] { "OK", "Cancel" }, 0);

			if (dialog.open() != 0) {
				return;
			}
			stopSimulation();
		}

		switchPage(targetIndex);
	}

	/**
	 * @return the index (0-2) of the flow-diagram dot at the given canvas
	 *         coordinates, or {@code -1} if no dot was hit.
	 */
	private int dotIndexAt(int x, int y) {
		int width = flowCanvas.getClientArea().width;
		int[] xs = dotCenters(width);
		int hitRadius = RADIUS_ACTIVE + 6;
		for (int i = 0; i < xs.length; i++) {
			int dx = x - xs[i];
			int dy = y - LINE_Y;
			if (dx * dx + dy * dy <= hitRadius * hitRadius) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Re-reads the colours that are painted in code from the now active stylesheet and applies them, so a
	 * change of the system's colour scheme is visible without restarting. The CSS engine restyles the
	 * widgets it owns (see {@code UiTheme.apply}), and everything else (the header box, the flow bar with its
	 * labels and the log dialog) is coloured here.
	 */
	public void refreshThemeColours() {
		if (parent == null || parent.isDisposed()) {
			return;
		}
		panelBackgroundHeaderAndFooter = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.HEADER_FOOTER);
		activeBlue = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.ACCENT);
		themeText = ThemeColors.color(parent.getDisplay(), ThemeColors.Key.TEXT);

		if (headerPanel != null && !headerPanel.isDisposed()) {
			headerPanel.setBackground(panelBackgroundHeaderAndFooter);
		}
		if (selectionLabel != null && !selectionLabel.isDisposed()) {
			selectionLabel.setBackground(panelBackgroundHeaderAndFooter);
			selectionLabel.setForeground(themeText);
		}
		if (flowPanel != null && !flowPanel.isDisposed()) {
			applyPanelBackgroundDeep(flowPanel);
		}
		// The marked steps (no profile, failed technology check) keep their red/yellow box, and the others fall
		// back to the bar's colour. Both are recomputed from the new panel colour.
		setProfileSelection(selectedProfileName, selectedProfileId);
		applyTechnologyConfigState();
		if (flowCanvas != null && !flowCanvas.isDisposed()) {
			flowCanvas.setBackground(panelBackgroundHeaderAndFooter);
			flowCanvas.redraw();
		}
		if (persoSimLogDialog != null && persoSimLogDialog.getShell() != null
				&& !persoSimLogDialog.getShell().isDisposed()) {
			persoSimLogDialog.applyPanelBackground(ThemeColors.color(parent.getDisplay(), ThemeColors.Key.PANEL));
		}
		parent.layout(true, true);

		// The old colours are not disposed: they belong to ThemeColors, which keeps them alive until the
		// display is disposed, and a widget or a paint listener may still hold one.
	}

	/**
	 * Paints the given composite and every composite and label below it with the panel colour. The flow bar
	 * consists of nested composites whose children took their colour from their parent when they were built.
	 *
	 * @param composite the root of the widget tree to colour
	 */
	private void applyPanelBackgroundDeep(Composite composite) {
		composite.setBackground(panelBackgroundHeaderAndFooter);
		for (Control child : composite.getChildren()) {
			if (child instanceof Composite nested) {
				applyPanelBackgroundDeep(nested);
			} else if (child instanceof Label label) {
				label.setBackground(panelBackgroundHeaderAndFooter);
				label.setForeground(themeText);
			}
		}
	}

	public boolean isSimulationRunning() {
		return STOP_SIMULATION.equals(btnStartSimulation.getText());
	}

	public void startSimulation() {
		// A new run starts without a pending password request and without a CHAT.
		clearPasswordRequest();
		simulation.setChat(null, null);

		// A profile must be selected/loaded before the simulation can start.
		// Otherwise send the user back to the Profile Selection page.
		if (!profileSelected) {
			switchPage(PROFILE_SELECTION_PAGE_INDEX);
			profileSelection.blinkSelectedFile();
			// Since nothing was started, keep the button in the stopped state.
			setStartSimulationText(START_SIMULATION);
			return;
		}

		// The selected technology has to be usable before anything is started: run its checks (as the
		// "Check" button of the configuration does). On a failure the user is sent to the Technology
		// Selection page, the checks run again there with their messages staying visible, and the
		// technology step of the flow bar is marked red.
		if (!technologySelection.runTechnologyChecks(false)) {
			switchPage(TECHNOLOGY_SELECTION_PAGE_INDEX);
			// The second run may succeed (something outside PersoSim changed meanwhile). Either way this
			// start is over (the user presses again) and the status line keeps the usual stopped text.
			setTechnologyCheckFailed(!technologySelection.runTechnologyChecks(true));
			setStartSimulationText(START_SIMULATION);
			setSimulation(SIMULATION_STOPPED);
			return;
		}
		setTechnologyCheckFailed(false);

		// Show the profile data on the Simulation page while the profile is still readable: loading it
		// into the simulator activates its object tree, after which protected data groups can no longer
		// be read for display (Simulation keeps this snapshot).
		simulation.refreshCredentials();

		// Load the selected profile into the running simulator so the simulation and the live
		// credential-status view reflect the chosen profile (fresh card state), not the
		// default profile loaded at startup.
		loadSelectedPersoIntoSimulator();

		String prefLastCommType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
		boolean isRemoteIfd = PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET.equals(prefLastCommType);
		boolean isVirtualPcsc = PreferenceConstants.PREF_COMM_TYPE_VIRTUAL.equals(prefLastCommType);
		boolean isExternalReader = PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA.equals(prefLastCommType)
				|| PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD.equals(prefLastCommType);

		boolean started;
		if (isRemoteIfd || isVirtualPcsc || isExternalReader) {
			ReaderPart readerPart = getReaderPart();
			if (isRemoteIfd || isVirtualPcsc) {
				if (ReaderType.STANDARD.equals(PreferencesHelper.getReaderType())) {
					// Standard Reader (Remote IFD or Virtual PCSC Driver): focus/prefill the
					// Simulation password field whenever the reader requests a password (PIN/CAN/PUK).
					readerPart.setPasswordRequestListener(this::handlePasswordRequest);
					readerPart.setPasswordRequestFinishedListener(this::handlePasswordRequestFinished);
					// The reader's CHAT line is shown on the Simulation page as well.
					readerPart.setChatListener(this::handleChat);
				} else {
					// Any other reader keeps the previous behaviour. The PIN/CAN/PUK entered
					// on the Simulation page is not used.
					readerPart.setPasswordRequestListener(null);
					readerPart.setPasswordRequestFinishedListener(null);
					readerPart.setChatListener(null);
				}
			}
			// (Re)start the selected technology's comm so Start Simulation works uniformly
			// for Remote IFD, Virtual PCSC Driver, VSmartcard and CL Verify A.
			readerPart.restartReader();
			// Only reflect "started" once the comm is actually running.
			started = readerPart.isCommRunning();
		} else {
			// No comm-based technology selected, so there is nothing to start.
			started = false;
		}

		if (started) {
			setStartSimulationText(STOP_SIMULATION);
			setSimulation("Simulation started");
			// The hint about the changed reader has done its job once the simulation runs with that reader.
			technologySelection.clearReaderTypeHint();
			// The counters now come from the running card, not from the profile.
			simulation.refreshCredentials();
			// Jump to the Simulation page only once the simulation is really running.
			switchPage(SIMULATION_PAGE_INDEX);
		} else {
			// Start failed / nothing started: stay in the stopped state.
			setStartSimulationText(START_SIMULATION);
			setSimulation(SIMULATION_STOPPED);
			simulation.refreshCredentials();
		}
	}

	/**
	 * Loads the profile selected on the Profile Selection page into the running in-process simulator
	 * ({@code de.persosim.simulator.Activator.getSim()}), so the simulation and the live credential
	 * status reflect the chosen profile. No-op if no profile is selected or the simulator is absent.
	 */
	private void loadSelectedPersoIntoSimulator() {
		Personalization perso = getSelectedPerso();
		if (perso == null) {
			return;
		}
		de.persosim.simulator.Activator simulatorActivator = de.persosim.simulator.Activator.getDefault();
		PersoSim sim = simulatorActivator == null ? null : simulatorActivator.getSim();
		if (sim == null) {
			return;
		}
		Personalization forSimulator = copyForSimulator(perso);
		if (forSimulator == null) {
			// Keep the simulator on the profile it already runs. The wizard's instance must not be
			// handed over, see copyForSimulator.
			return;
		}
		sim.loadPersonalization(forSimulator);
	}

	/**
	 * Copies the profile for the simulator, because loading activates the object tree: afterwards
	 * {@code setSecStatus} is denied ("cannot be set after leaving the personalization phase"), so the
	 * same instance cannot be loaded a second time, as every further "Start Simulation" would do. The
	 * wizard therefore keeps its own instance (still editable and fully readable for the Retrieved Data
	 * view) and each start gets a fresh copy with a fresh card state.
	 * <p>
	 * The copy is the XStream round trip that also writes/reads the {@code .perso} files, so unsaved
	 * edits are copied along.
	 *
	 * @param perso the profile shown in the wizard
	 * @return the copy, or {@code null} if it could not be created
	 */
	private static Personalization copyForSimulator(Personalization perso) {
		try {
			StringWriter writer = new StringWriter();
			PersonalizationFactory.marshal(perso, writer);
			Object copy = PersonalizationFactory.unmarshal(new StringReader(writer.toString()));
			if (copy instanceof Personalization copiedPerso) {
				return copiedPerso;
			}
			BasicLogger.log(ProcessWizard.class,
					"Copy of the selected profile is not a personalization: " + copy, LogLevel.WARN);
		} catch (RuntimeException e) {
			BasicLogger.logException(ProcessWizard.class, "Selected profile could not be copied for the simulator", e,
					LogLevel.WARN);
		}
		return null;
	}

	/**
	 * Invoked (possibly off the UI thread) when the reader requests a password. For
	 * a Standard Reader (Remote IFD or Virtual PCSC Driver) the Simulation page's
	 * prompt is updated to the requested type (e.g. "Enter PIN") and the focus is
	 * moved to the password field so the user can enter the PIN/CAN/PUK there.
	 *
	 * @param prompt the reader's prompt text, e.g. "Enter PIN" / "Enter CAN" / "Enter PUK"
	 */
	private void handlePasswordRequest(String prompt) {
		String prefLastCommType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
		boolean supportedComm = PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET.equals(prefLastCommType)
				|| PreferenceConstants.PREF_COMM_TYPE_VIRTUAL.equals(prefLastCommType);
		if (!supportedComm || parent.isDisposed()) {
			return;
		}
		// syncExec, not asyncExec: the reader calls getPin() right after announcing the prompt and consumes
		// the "Automatic Input" answer there, so the answer for this prompt (armed by setPasswordPrompt) has to
		// be in place before this call returns. With asyncExec it would only work because readPin() happens to
		// enable its keys through syncExec first, which flushes the queue. Without such a flush the request
		// almost always picks up the answer armed for the previous prompt.
		parent.getDisplay().syncExec(() -> {
			if (!parent.isDisposed()) {
				simulation.setPasswordPrompt(prompt);
				simulation.focusAutoPassword();
				if (asksForPassword(prompt)) {
					// The user has to act: flash the input field and mark the simulation step.
					simulation.requestPasswordAttention();
					setPasswordRequestPending(true);
				} else {
					// The reader shows something else, so nothing is awaited right now.
					clearPasswordRequest();
				}
			}
		});
	}

	/**
	 * Invoked when the reader's password request ended (the value was delivered, also via Automatic
	 * Input, the entry was cancelled or the request aborted), i.e. the protocol carries on. Restores
	 * the default colours of the password field and the flow bar. May run off the UI thread.
	 */
	private void handlePasswordRequestFinished() {
		if (parent.isDisposed()) {
			return;
		}
		parent.getDisplay().asyncExec(() -> {
			if (!parent.isDisposed()) {
				clearPasswordRequest();
			}
		});
	}

	/**
	 * Invoked when the reader displays a new CHAT: the terminal type and the requested access rights
	 * of the authentication that is starting. May run off the UI thread.
	 *
	 * @param text    the line as the reader displays it, empty where the CHAT was dropped
	 * @param tooltip the hover explanation of the line, or {@code null}
	 */
	private void handleChat(String text, String tooltip) {
		if (parent.isDisposed()) {
			return;
		}
		parent.getDisplay().asyncExec(() -> {
			if (!parent.isDisposed()) {
				simulation.setChat(text, tooltip);
			}
		});
	}

	/** Drops the password highlighting of the input field and the flow bar. */
	private void clearPasswordRequest() {
		setPasswordRequestPending(false);
		simulation.clearPasswordAttention();
	}

	/**
	 * @param prompt the text the reader displays
	 * @return whether it asks for a password the user has to enter (PIN, CAN or PUK)
	 */
	private static boolean asksForPassword(String prompt) {
		if (prompt == null) {
			return false;
		}
		String upper = prompt.toUpperCase();
		return upper.contains("PIN") || upper.contains("CAN") || upper.contains("PUK");
	}

	public void stopSimulation() {
		stopSimulation(false);
	}

	/**
	 * Stops the running simulation.
	 *
	 * @param causedByCommand whether a command caused the stop. Then nothing it finds opens a dialog
	 */
	private void stopSimulation(boolean causedByCommand) {
		String prefLastCommType = PersoSimPreferenceManager.getPreference(PreferenceConstants.PREF_LAST_COMM_TYPE);
		boolean isRemoteIfd = PreferenceConstants.PREF_COMM_TYPE_WEBSOCKET.equals(prefLastCommType);
		boolean isVirtualPcsc = PreferenceConstants.PREF_COMM_TYPE_VIRTUAL.equals(prefLastCommType);
		boolean isExternalReader = PreferenceConstants.PREF_COMM_TYPE_CLVERIFYA.equals(prefLastCommType)
				|| PreferenceConstants.PREF_COMM_TYPE_VSMARTCARD.equals(prefLastCommType);

		boolean stopped = true;
		if (isRemoteIfd || isVirtualPcsc || isExternalReader) {
			// Stop the active comm so Stop Simulation works uniformly for every technology
			// (WebsocketComm / VirtualDriverComm / CL Verify A / VSmartcard adapter).
			ReaderPart readerPart = getReaderPart();
			readerPart.switchReaderType(ReaderType.NONE, null, false);
			if (isRemoteIfd || isVirtualPcsc) {
				// WebsocketComm / VirtualDriverComm expose a reliable running flag, so we
				// can confirm the stop. For CL Verify A / VSmartcard, isCommRunning()
				// reflects external-hardware reachability (not our run state) and stays
				// true after stopping, so the synchronous stop above is authoritative.
				stopped = !readerPart.isCommRunning();
			}
		}

		if (stopped) {
			// No password request is pending, and no authentication is running.
			clearPasswordRequest();
			simulation.setChat(null, null);
			setStartSimulationText(START_SIMULATION);
			setSimulation(SIMULATION_STOPPED);
			// Back to the selected profile's counters. The card of the stopped run is not shown.
			simulation.refreshCredentials(causedByCommand);
		} else {
			// Stop failed: keep showing the running state.
			setStartSimulationText(STOP_SIMULATION);
			setSimulation("Simulation started");
		}
	}

	private void updateBackNextVisibility() {
		btnBack.setVisible(currentIndex > 0);
		btnNext.setVisible(currentIndex < pages.length - 1);
		wizardBar.layout(true, true);
	}

	/**
	 * Names the selected profile in the flow bar by its file alone, for a caller that does not know
	 * which profile the file contains.
	 *
	 * @param name the profile file's name, or {@code null} for "no profile"
	 */
	public void setProfileSelection(String name) {
		setProfileSelection(name, null);
	}

	/**
	 * Names the selected profile in the flow bar as "Profile: &lt;profile id&gt; (&lt;file&gt;)".
	 *
	 * @param name      the profile file's name, or {@code null} for "no profile"
	 * @param profileId the id of the profile the file holds
	 *                  ({@link RetrievedDataPanel#profileNameOf}), or {@code null} if not known
	 */
	public void setProfileSelection(String name, String profileId) {
		boolean noProfile = name == null || name.isBlank();
		profileSelected = !noProfile;
		selectedProfileName = noProfile ? null : name;
		selectedProfileId = noProfile ? null : profileId;
		if (simulation != null) {
			// A different profile (or none) must be read again on the Simulation page.
			simulation.invalidateDisplayedData();
		}
		String text = PROFILE_LABEL_PREFIX + (noProfile ? NO_PROFILE_SELECTED
				: RetrievedDataPanel.profileLabel(selectedProfileId, name));
		setFlowLabelText(flowLabels[0], text);
		// Mark the missing selection with a red box behind the (black) text and a red dot above it. A
		// null background falls back to the inherited one, i.e. the flow bar's grey.
		markStep(PROFILE_SELECTION_PAGE_INDEX, profileMarkColor());
		if (flowCanvas != null && !flowCanvas.isDisposed()) {
			flowCanvas.redraw();
		}
		flowLabels[0].getParent().layout(true, true);
		flowDiagramComposite.layout(true, true);
	}

	/**
	 * A command ("loadperso" from the PersoSimController, the console or the log window) loaded a profile
	 * into the simulator, and the Profile Selection page now shows it. That page is brought to the front,
	 * whichever page was on screen, and a running simulation is stopped: it was started for the profile shown
	 * before, and its technology would go on serving a card the user did not start it for. The stop is logged
	 * as a WARN with its reason, and no dialog opens, since a script may be driving the application.
	 * <p>
	 * Stopping ends the reader connection only. The simulator keeps the card the command loaded.
	 *
	 * @param loadedProfile the file name of the loaded profile, for the log
	 * @param remoteCall    whether the command came through the remote control (the PersoSimController)
	 */
	public void profileLoadedByCommand(String loadedProfile, boolean remoteCall) {
		if (isSimulationRunning()) {
			BasicLogger.log(ProcessWizard.class, stopReasonForLoadedProfile(loadedProfile, remoteCall), LogLevel.WARN);
			stopSimulation(true);
		}
		if (currentIndex != PROFILE_SELECTION_PAGE_INDEX) {
			switchPage(PROFILE_SELECTION_PAGE_INDEX);
		}
		if (simulation != null && !simulation.isDisposed()) {
			simulation.invalidateDisplayedData();
			// Open no dialog: the controller drives the application from a script, nobody may be at the screen.
			simulation.refreshCredentials(true);
		}
	}

	/**
	 * @param loadedProfile the file name of the loaded profile
	 * @param remoteCall    whether the command came through the remote control
	 * @return the log line saying why the running simulation was stopped
	 */
	static String stopReasonForLoadedProfile(String loadedProfile, boolean remoteCall) {
		return "Simulation stopped: the profile '" + loadedProfile + "' was loaded by "
				+ (remoteCall ? "an external PersoSimController call (loadperso over the remote control)"
						: "a loadperso command")
				+ ", so the running simulation no longer belongs to the selected profile.";
	}

	public void setTechnologySelection(String name) {
		String text = TECHNOLOGY_LABEL_PREFIX + (name == null ? "" : name);
		setFlowLabelText(flowLabels[1], text);
		applyTechnologyConfigState();
		flowLabels[1].getParent().layout(true, true);
		flowDiagramComposite.layout(true, true);
		simulation.updateAutoPasswordPanelStatus();
	}

	public void setSimulation(String status) {
		setFlowLabelText(flowLabels[2], status);
		applyPasswordRequestState();
		flowLabels[2].getParent().layout(true, true);
		flowDiagramComposite.layout(true, true);
	}

	public void setStartSimulationText(String text) {
		btnStartSimulation.setText(text);
		applyStartSimulationTooltip(startBlockedReasons());
		wizardBar.layout(true, true);
	}

	/**
	 * Shows a progress indicator on top of the Start/Stop button and runs the given
	 * (UI-thread-blocking) start/stop work afterwards, so the indicator and the
	 * "Starting…/Stopping…" label paint before the work freezes the UI thread.
	 *
	 * @param busyText label shown on the button while the work runs
	 * @param work     the start/stop action to perform
	 */
	private void runWithProgress(String busyText, Runnable work) {
		setBusy(true, busyText);
		parent.getDisplay().asyncExec(() -> {
			try {
				work.run();
			} finally {
				setBusy(false, null);
			}
		});
	}

	/**
	 * Toggles the start/stop busy state: shows/hides the progress bar above the
	 * Start/Stop button and disables the button while busy. A non-{@code null}
	 * {@code busyText} is shown on the button. Otherwise its text is left untouched
	 * (so the start/stop result text set meanwhile is preserved).
	 */
	private void setBusy(boolean busy, String busyText) {
		if (btnStartSimulation == null || btnStartSimulation.isDisposed()) {
			return;
		}
		if (busy && busyText != null) {
			btnStartSimulation.setText(busyText);
			btnStartSimulation.setToolTipText(busyText);
		}
		if (busy) {
			btnStartSimulation.setEnabled(false);
			// The disabled fill comes from the stylesheet ("Button:disabled"), and a button that is styled
			// while it is enabled would keep the enabled colour.
			ThemeApplier.apply(btnStartSimulation);
		} else {
			updateStartSimulationEnabled();
		}
		if (startStopProgress != null && !startStopProgress.isDisposed()) {
			((GridData) startStopProgress.getLayoutData()).exclude = !busy;
			if (busy) {
				startStopProgress.start();
			} else {
				startStopProgress.stop();
			}
		}
		wizardBar.layout(true, true);
		if (busy) {
			// Force the indicator and label to paint before the (UI-thread-blocking)
			// start/stop work runs, so progress is actually visible.
			wizardBar.update();
		}
	}

	/**
	 * Reports the state of the Profile Selection page that decides whether the simulation may be started: it
	 * may not while no profile is selected or the selected one has unsaved changes. The button is enabled only
	 * if the selected technology is validly configured as well, and says why not in its tooltip.
	 *
	 * @param selected         whether a profile is selected
	 * @param unsavedChanges   whether the Retrieved Data of that profile holds changes not saved yet
	 */
	public void setProfileState(boolean selected, boolean unsavedChanges) {
		profileReadyToStart = selected;
		profileHasUnsavedChanges = unsavedChanges;
		updateStartSimulationEnabled();
	}

	/** Why the simulation cannot be started while no profile is selected. */
	static final String NO_PROFILE_REASON = "No profile is selected. Choose one on the Profile Selection page.";
	/** Why the simulation cannot be started while the profile has unsaved changes. */
	static final String UNSAVED_CHANGES_REASON = "The profile has unsaved changes. Save them with \"Done\" in "
			+ "Retrieved Data on the Profile Selection page first.";
	/** Why the simulation cannot be started while the technology's configuration holds an invalid value. */
	static final String TECHNOLOGY_ERROR_REASON = "The configuration of the selected technology contains an invalid "
			+ "value. Correct the field marked red on the Technology Selection page.";
	/** Why the simulation cannot be started while the technology's configuration carries a warning. */
	static final String TECHNOLOGY_WARNING_REASON = "The configuration of the selected technology has a warning - "
			+ "check the field marked yellow on the Technology Selection page.";

	/**
	 * The rule behind the button's enablement, without widgets so it can be checked on its own.
	 *
	 * @param simulationRunning whether the simulation runs. Then the button stops it, which is always possible
	 * @param profileSelected   whether a profile is selected
	 * @param unsavedChanges    whether the selected profile has unsaved changes
	 * @param technologyState   the most severe state of the selected technology's validated fields
	 * @return every reason why the simulation cannot be started, in the order of the wizard's pages, or empty
	 *         when the button may be pressed
	 */
	static List<String> startBlockedReasons(boolean simulationRunning, boolean profileSelected,
			boolean unsavedChanges, State technologyState) {
		List<String> reasons = new ArrayList<>();
		if (simulationRunning) {
			return reasons;
		}
		if (!profileSelected) {
			reasons.add(NO_PROFILE_REASON);
		} else if (unsavedChanges) {
			reasons.add(UNSAVED_CHANGES_REASON);
		}
		if (technologyState == State.ERROR) {
			reasons.add(TECHNOLOGY_ERROR_REASON);
		} else if (technologyState == State.WARNING) {
			reasons.add(TECHNOLOGY_WARNING_REASON);
		}
		return reasons;
	}

	/**
	 * @param buttonText what the button says ("Start Simulation", "Stop Simulation")
	 * @param reasons    why it is greyed out, empty while it may be pressed
	 * @return the button's tooltip: its own text while it may be pressed, otherwise the reasons
	 */
	static String startTooltip(String buttonText, List<String> reasons) {
		if (reasons.isEmpty()) {
			return buttonText;
		}
		StringBuilder tooltip = new StringBuilder("The simulation cannot be started:");
		for (String reason : reasons) {
			tooltip.append("\n\u2022 ").append(reason);
		}
		return tooltip.toString();
	}

	/** @return the current reasons why the simulation cannot be started */
	private List<String> startBlockedReasons() {
		return startBlockedReasons(isSimulationRunning(), profileReadyToStart, profileHasUnsavedChanges,
				technologyConfigState);
	}

	/**
	 * Puts the tooltip on the button and, only while it is greyed out, the same text on its container,
	 * where Windows delivers the mouse events of a disabled control.
	 */
	private void applyStartSimulationTooltip(List<String> reasons) {
		String tooltip = startTooltip(btnStartSimulation.getText(), reasons);
		btnStartSimulation.setToolTipText(tooltip);
		if (startStopContainer != null && !startStopContainer.isDisposed()) {
			startStopContainer.setToolTipText(reasons.isEmpty() ? null : tooltip);
		}
	}

	/**
	 * Reports the check state of the configuration shown on the Technology Selection page. Anything
	 * but {@link State#OK} blocks starting the simulation (though never stopping a running one)
	 * and marks the technology step of the flow bar (yellow for a warning, red for an error).
	 *
	 * @param state the most severe state among the selected technology's validated fields
	 */
	public void setTechnologyConfigState(State state) {
		technologyConfigState = state == null ? State.OK : state;
		// A changed configuration invalidates the previous check result.
		technologyCheckFailed = false;
		updateStartSimulationEnabled();
		applyTechnologyConfigState();
	}

	/**
	 * Marks the technology step because a check of the selected technology failed: the configuration may
	 * be valid, yet the technology is not usable (driver not running, port taken, no paired device). The
	 * mark disappears with the next successful check or as soon as the configuration changes.
	 *
	 * @param failed whether the last check failed
	 */
	/**
	 * Marks or unmarks the technology step because its checks failed or pass again. Public because
	 * the configuration panels report each new verdict of their own (the "Check" button, a device that
	 * was just paired): a mark set by a failed start check has to go as soon as the cause is gone.
	 *
	 * @param failed whether something known to prevent the simulation from starting was found
	 */
	public void setTechnologyCheckFailed(boolean failed) {
		technologyCheckFailed = failed;
		applyTechnologyConfigState();
	}

	/**
	 * Marks the technology step of the flow bar according to the configuration state: the label keeps
	 * its black text and gets a box in the state's colour behind it (yellow for a warning, red for an
	 * error), while a valid configuration restores the plain panel background. The dot is painted by
	 * {@link #addPaintListener()}, which reads the same state.
	 */
	private void applyTechnologyConfigState() {
		if (flowLabels[TECHNOLOGY_SELECTION_PAGE_INDEX] == null
				|| flowLabels[TECHNOLOGY_SELECTION_PAGE_INDEX].isDisposed()) {
			return;
		}
		// A null background falls back to the inherited one, i.e. the flow bar's grey.
		markStep(TECHNOLOGY_SELECTION_PAGE_INDEX, configStateColor());
		if (flowCanvas != null && !flowCanvas.isDisposed()) {
			flowCanvas.redraw();
		}
	}

	/**
	 * Marks a step of the flow bar with the given colour, or clears the mark for {@code null}. The label's
	 * text colour comes along: on the yellow it has to be dark, everywhere else it is the ordinary text
	 * colour of the scheme.
	 *
	 * @param index      the step's index within {@link #pages}
	 * @param markColour the colour to mark it with, or {@code null} for no mark
	 */
	private void markStep(int index, Color markColour) {
		Label label = flowLabels[index];
		if (label == null || label.isDisposed()) {
			return;
		}
		label.setBackground(markColour);
		Display display = label.getDisplay();
		boolean warning = markColour != null
				&& markColour.equals(ThemeColors.color(display, ThemeColors.Key.STATE_WARNING));
		label.setForeground(ThemeColors.color(display,
				warning ? ThemeColors.Key.STATE_WARNING_TEXT : ThemeColors.Key.TEXT));
	}

	/**
	 * @param index the step's index within {@link #pages}
	 * @return the colour marking this step because of something the user must fix (red if no profile
	 *         is selected, yellow/red for an invalid technology configuration), or {@code null}
	 *         while the step is fine
	 */
	private Color stepMarkColor(int index) {
		if (index == PROFILE_SELECTION_PAGE_INDEX) {
			return profileMarkColor();
		}
		if (index == TECHNOLOGY_SELECTION_PAGE_INDEX) {
			return configStateColor();
		}
		if (index == SIMULATION_PAGE_INDEX) {
			return passwordRequestPending ? ThemeColors.color(flowDisplay(), ThemeColors.Key.STATE_WARNING) : null;
		}
		return null;
	}

	/**
	 * @return red while no profile is selected, otherwise {@code null} (which restores the widget's
	 *         inherited background)
	 */
	private Color profileMarkColor() {
		return profileSelected ? null : ThemeColors.color(flowDisplay(), ThemeColors.Key.STATE_ERROR);
	}

	/**
	 * @return the colour marking the current technology configuration state, or {@code null} for
	 *         {@link State#OK} (which restores the widget's inherited background)
	 */
	private Color configStateColor() {
		if (technologyCheckFailed) {
			// A failed check is as hard as an invalid value: the simulation cannot run like this.
			return ThemeColors.color(flowDisplay(), ThemeColors.Key.STATE_ERROR);
		}
		var display = flowDisplay();
		switch (technologyConfigState) {
		case ERROR:
			return ThemeColors.color(display, ThemeColors.Key.STATE_ERROR);
		case WARNING:
			return ThemeColors.color(display, ThemeColors.Key.STATE_WARNING);
		case OK:
		default:
			return null;
		}
	}

	/** @return the display to take the marking colours from, also usable before the canvas exists. */
	private Display flowDisplay() {
		return flowCanvas != null && !flowCanvas.isDisposed() ? flowCanvas.getDisplay() : parent.getDisplay();
	}

	/** Applies the collected conditions to the "Start Simulation" button's enablement. */
	private void updateStartSimulationEnabled() {
		if (btnStartSimulation == null || btnStartSimulation.isDisposed()) {
			return;
		}
		// While the simulation runs the button stops it, and that must stay possible regardless of
		// the profile/configuration state (startBlockedReasons returns no reasons then).
		List<String> reasons = startBlockedReasons();
		btnStartSimulation.setEnabled(reasons.isEmpty());
		applyStartSimulationTooltip(reasons);
		ThemeApplier.apply(btnStartSimulation);
	}

	/**
	 * Submits the password entered/confirmed on the Simulation page to the running
	 * reader process. For a Standard Reader the value is delivered to the blocked
	 * PIN/CAN/PUK request so the simulation can continue.
	 *
	 * @param password the password value entered by the user
	 */
	public void submitStandardReaderPassword(String password) {
		// Password entered and confirmed: drop the highlighting again.
		setPasswordRequestPending(false);
		getReaderPart().submitPassword(password);
	}

	/**
	 * Marks (or unmarks) the simulation step of the flow bar while a password is awaited: the dot
	 * turns yellow and the label keeps its black text on a yellow box, exactly like the warning
	 * marking of the other steps.
	 *
	 * @param pending whether the reader waits for a password
	 */
	private void setPasswordRequestPending(boolean pending) {
		passwordRequestPending = pending;
		applyPasswordRequestState();
	}

	/** Applies the current password-request state to the simulation step's label and dot. */
	private void applyPasswordRequestState() {
		if (flowLabels[SIMULATION_PAGE_INDEX] == null || flowLabels[SIMULATION_PAGE_INDEX].isDisposed()) {
			return;
		}
		markStep(SIMULATION_PAGE_INDEX, stepMarkColor(SIMULATION_PAGE_INDEX));
		if (flowCanvas != null && !flowCanvas.isDisposed()) {
			flowCanvas.redraw();
		}
	}

	/**
	 * @return the personalization of the profile currently selected on the Profile
	 *         Selection page, or {@code null} if none is selected.
	 */
	public Personalization getSelectedPerso() {
		return profileSelection.getSelectedPerso();
	}

	/**
	 * @return the file name of the profile currently selected on the Profile Selection page (as
	 *         shown in the flow bar), or {@code null} if none is selected.
	 */
	public String getSelectedProfileName() {
		return profileSelected ? selectedProfileName : null;
	}

	/**
	 * @return {@code true} while a Change PIN process is in progress (the reader's
	 *         CHAT requests PIN Management), in which case no value must be
	 *         pre-filled into the Simulation page's password field.
	 */
	public boolean isPinManagementRequested() {
		return getReaderPart().isPinManagementRequested();
	}

	public ReaderPart getReaderPart() {
		MPart mPart = partService.findPart("de.persosim.driver.connector.ui.parts.reader");
		// disable reader while configuring
		ReaderPart readerPart = null;
		if (mPart != null && mPart.getObject() instanceof ReaderPart rPart) {
			readerPart = rPart;
		} else {
			// just a fallback to keep it working
			readerPart = new ReaderPart();
		}
		return readerPart;
	}

	public EPartService getPartService() {
		return partService;
	}
}