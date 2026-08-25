package de.persosim.rcp.wizard;

import org.eclipse.swt.widgets.Composite;

/**
 * The bar at the bottom of a wizard page holding the flow diagram: the three dots with their captions.
 * <p>
 * A class of its own for the same reason as {@link WizardHeaderRow}: only an element selector reliably
 * reaches it, so the theme paints the bar itself and not with the window's surface. Everything inside it
 * (the canvas, the caption row and its labels) has no rule and therefore takes this bar's colour.
 */
public class WizardFlowBar extends Composite {

	/**
	 * @param parent the page's footer area
	 * @param style  the SWT style
	 */
	public WizardFlowBar(Composite parent, int style) {
		super(parent, style);
	}
}
