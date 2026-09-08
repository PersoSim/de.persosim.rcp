package de.persosim.rcp.wizard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * How the flow bar shares its width among the three step labels. Without a limit a long text runs into
 * its neighbour, as a profile file name like {@code nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso} does: the
 * labels overlap in the middle of the bar.
 * <p>
 * Needs no display: {@link ProcessWizard#shareWidths(int[], int)} is arithmetic.
 */
public class FlowBarLabelTest {

	private static int sum(int[] values) {
		int total = 0;
		for (int value : values) {
			total += value;
		}
		return total;
	}

	/** Everything fits: nobody is cut back. */
	@Test
	public void testEverybodyKeepsWhatItNeedsWhenThereIsRoom() {
		int[] want = { 120, 160, 100 };

		int[] allowed = ProcessWizard.shareWidths(want, 800);

		assertEquals(120, allowed[0]);
		assertEquals(160, allowed[1]);
		assertEquals(100, allowed[2]);
	}

	/**
	 * The point of the sharing: the long label uses the room its short neighbours do not need. An equal
	 * third would have cut it back to 200 although 320 were free.
	 */
	@Test
	public void testALongLabelMayUseWhatTheShortOnesLeave() {
		int[] want = { 520, 140, 120 };

		int[] allowed = ProcessWizard.shareWidths(want, 600);

		assertEquals("the short labels get what they need", 140, allowed[1]);
		assertEquals(120, allowed[2]);
		assertEquals("the long one gets the rest", 340, allowed[0]);
		assertEquals("the whole width is used", 600, sum(allowed));
	}

	/** Where even that is not enough, the labels that do not fit share what is left. */
	@Test
	public void testWhatStillDoesNotFitIsSharedEqually() {
		int[] want = { 500, 500, 60 };

		int[] allowed = ProcessWizard.shareWidths(want, 400);

		assertEquals(60, allowed[2]);
		assertEquals(170, allowed[0]);
		assertEquals(170, allowed[1]);
		assertEquals("the whole width is used", 400, sum(allowed));
	}

	/** No label gets more than it asked for, and the total never exceeds the row, so labels cannot overlap. */
	@Test
	public void testNobodyGetsMoreThanItWantedAndTheRowIsNeverExceeded() {
		int[][] cases = { { 300, 300, 300 }, { 900, 10, 10 }, { 10, 900, 10 }, { 0, 0, 700 }, { 5, 5, 5 } };
		for (int free : new int[] { 0, 1, 50, 320, 640, 5000 }) {
			for (int[] want : cases) {
				int[] allowed = ProcessWizard.shareWidths(want, free);
				for (int i = 0; i < want.length; i++) {
					assertTrue("more than wanted: " + allowed[i] + " > " + want[i], allowed[i] <= want[i]);
					assertTrue("negative width", allowed[i] >= 0);
				}
				assertTrue("the row is exceeded: " + sum(allowed) + " > " + free, sum(allowed) <= Math.max(0, free));
			}
		}
	}

	/** A row without room leaves nothing to show, so the layout paints no text at all. */
	@Test
	public void testNoRoomLeavesNothing() {
		int[] allowed = ProcessWizard.shareWidths(new int[] { 200, 200, 200 }, 0);

		assertEquals(0, sum(allowed));
	}
}
