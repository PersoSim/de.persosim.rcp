package de.persosim.rcp.wizard;

import org.eclipse.swt.widgets.Composite;

/**
 * The box at the top of a wizard page holding the page title and the "Info" button.
 * <p>
 * A class of its own so the stylesheet can name it. See {@link WizardLeftPanel} for why only an element
 * selector reliably reaches a widget of ours. As a plain {@link Composite} with no rule this row would get
 * the surface it sits on (the window) from the theme, whatever colour the code painted on it.
 * The rule is {@code Composite.headerFooter}, a step darker than a panel.
 */
public class WizardHeaderRow extends Composite {

	/**
	 * @param parent the page's header area
	 * @param style  the SWT style
	 */
	public WizardHeaderRow(Composite parent, int style) {
		super(parent, style);
	}
}
