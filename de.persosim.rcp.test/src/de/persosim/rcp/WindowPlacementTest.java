package de.persosim.rcp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.junit.Test;

/**
 * Where the application window opens. Display-free: it is arithmetic, not a widget.
 * <p>
 * The launcher centres its splash on the primary monitor, and the model gives the window a size but no
 * position, so without centring the window appears somewhere else and the hand-over looks like a splash
 * shown twice. Centring the window on the same monitor makes it grow out of the splash.
 */
public class WindowPlacementTest {

	/** The startup of a shipped build: 1920x1040 primary monitor, 1200x700 window. */
	@Test
	public void testTheWindowEndsWhereTheSplashWas() {
		Point position = LifeCycle.centredPosition(new Rectangle(0, 0, 1920, 1040), 1200, 700);

		assertEquals(new Point(360, 170), position);
		// The splash is at 832,392 and is 256x256, so its centre is 960,520, and so is the window's.
		assertEquals("the two do not share a centre", new Point(960, 520),
				new Point(position.x + 1200 / 2, position.y + 700 / 2));
	}

	/** The area's own origin counts: a second monitor, or a task bar that shrinks the client area. */
	@Test
	public void testAnAreaThatDoesNotStartAtTheOrigin() {
		assertEquals(new Point(1920 + 360, 40 + 135),
				LifeCycle.centredPosition(new Rectangle(1920, 40, 1920, 970), 1200, 700));
	}

	/** Without a size in the model nothing is decided here. e4 places the window itself. */
	@Test
	public void testWithoutASizeNothingIsDecided() {
		Rectangle area = new Rectangle(0, 0, 1920, 1040);
		assertNull(LifeCycle.centredPosition(area, 0, 700));
		assertNull(LifeCycle.centredPosition(area, 1200, 0));
		assertNull(LifeCycle.centredPosition(area, -1, -1));
		assertNull(LifeCycle.centredPosition(null, 1200, 700));
	}

	/**
	 * A window larger than the screen is left alone: centring it would put its title bar above the top
	 * edge, where it can no longer be grabbed.
	 */
	@Test
	public void testAWindowLargerThanTheScreenIsLeftAlone() {
		assertNull(LifeCycle.centredPosition(new Rectangle(0, 0, 1024, 768), 1200, 700));
		assertNull(LifeCycle.centredPosition(new Rectangle(0, 0, 1024, 768), 1000, 800));
	}

	/** An exact fit sits at the area's origin, not at a negative offset. */
	@Test
	public void testAWindowThatFillsTheScreen() {
		assertEquals(new Point(0, 0), LifeCycle.centredPosition(new Rectangle(0, 0, 1200, 700), 1200, 700));
	}
}
