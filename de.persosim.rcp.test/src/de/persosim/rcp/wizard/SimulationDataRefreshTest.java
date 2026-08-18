package de.persosim.rcp.wizard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.platform.Layer;

/**
 * Tests when the Simulation page fills its Retrieved Data view again. The relevant case is "no profile":
 * comparing the personalizations alone treats it as unchanged ({@code null == null}) and would leave the
 * previously selected profile's data on the page.
 */
public class SimulationDataRefreshTest {

	/** Two distinguishable stand-ins. The decision only compares identities. */
	private final Personalization one = emptyPersonalization();
	private final Personalization other = emptyPersonalization();

	/** @return a personalization that carries nothing, since only its identity matters here */
	private static Personalization emptyPersonalization() {
		return new Personalization() {

			@Override
			public List<Layer> getLayerList() {
				return List.of();
			}

			@Override
			public void initialize() {
				// nothing to build
			}
		};
	}

	/** After an invalidation the view is filled again, even when there is no profile to show. */
	@Test
	public void testWithoutAProfileTheViewIsStillReset() {
		assertTrue("the view would keep the previous profile's data",
				Simulation.needsDataUpdate(false, null, null));
	}

	/** The same profile is not read again: loading it into the simulator makes it unreadable. */
	@Test
	public void testTheSameProfileIsShownOnlyOnce() {
		assertFalse(Simulation.needsDataUpdate(true, one, one));
	}

	/** Another profile, or none, replaces the displayed one. */
	@Test
	public void testAChangedSelectionIsShown() {
		assertTrue(Simulation.needsDataUpdate(true, one, other));
		assertTrue(Simulation.needsDataUpdate(true, one, null));
		assertTrue(Simulation.needsDataUpdate(true, null, one));
	}

	/** A first refresh fills the view, whatever is selected. */
	@Test
	public void testTheFirstRefreshAlwaysFills() {
		assertTrue(Simulation.needsDataUpdate(false, null, one));
		assertTrue(Simulation.needsDataUpdate(false, one, one));
	}
}
