package de.persosim.rcp.wizard;

import de.persosim.driver.connector.ui.theme.ThemeColors;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

/**
 * A lightweight, owner-drawn indeterminate progress bar: a light track with an
 * accent chunk that slides across it. Because it is fully rendered with a
 * {@link GC} and animated via {@link org.eclipse.swt.widgets.Display#timerExec},
 * it looks and behaves identically on Windows, Linux and macOS, unlike the native
 * {@code SWT.INDETERMINATE} {@link org.eclipse.swt.widgets.ProgressBar} (whose
 * style and animation differ per platform).
 */
public class IndeterminateProgressBar extends Canvas {

	private static final int INTERVAL_MS = 30;
	private static final int STEP_PX = 4;
	private static final int DEFAULT_WIDTH = 160;
	private static final int DEFAULT_HEIGHT = 8;

	private final Color barColor;

	private boolean running;
	private int position;
	private final Runnable ticker;

	/**
	 * @param parent   the parent composite
	 * @param barColor the accent colour of the moving chunk, owned by the caller
	 *                 (not disposed here)
	 */
	public IndeterminateProgressBar(Composite parent, Color barColor) {
		super(parent, SWT.DOUBLE_BUFFERED);
		this.barColor = barColor;


		ticker = new Runnable() {
			@Override
			public void run() {
				if (isDisposed() || !running) {
					return;
				}
				position += STEP_PX;
				int width = getClientArea().width;
				if (width > 0 && position > width) {
					position = -chunkWidth();
				}
				redraw();
				getDisplay().timerExec(INTERVAL_MS, this);
			}
		};

		addPaintListener(e -> paint(e.gc));
		addDisposeListener(e -> {
			running = false;
			getDisplay().timerExec(-1, ticker);
		});
	}

	/** Makes the bar visible and starts the animation. */
	public void start() {
		if (running) {
			return;
		}
		running = true;
		position = -chunkWidth();
		setVisible(true);
		getDisplay().timerExec(INTERVAL_MS, ticker);
	}

	/** Stops the animation and hides the bar. */
	public void stop() {
		running = false;
		getDisplay().timerExec(-1, ticker);
		if (!isDisposed()) {
			setVisible(false);
		}
	}

	private int chunkWidth() {
		int w = getClientArea().width;
		return Math.max(24, w / 3);
	}

	private void paint(GC gc) {
		Rectangle area = getClientArea();
		if (area.width <= 0 || area.height <= 0) {
			return;
		}
		gc.setAntialias(SWT.ON);
		int arc = area.height;
		// Looked up on every paint, so a colour scheme change is picked up (and no colour is held).
		gc.setBackground(ThemeColors.color(getDisplay(), ThemeColors.Key.PROGRESS_TRACK));
		gc.fillRoundRectangle(0, 0, area.width, area.height, arc, arc);
		gc.setBackground(barColor);
		gc.fillRoundRectangle(position, 0, chunkWidth(), area.height, arc, arc);
	}

	@Override
	public Point computeSize(int wHint, int hHint, boolean changed) {
		int width = wHint == SWT.DEFAULT ? DEFAULT_WIDTH : wHint;
		int height = hHint == SWT.DEFAULT ? DEFAULT_HEIGHT : hHint;
		return new Point(width, height);
	}
}
