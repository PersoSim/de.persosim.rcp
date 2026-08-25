package de.persosim.rcp.wizard;

import org.eclipse.swt.widgets.Composite;

/**
 * The left panel of a wizard page: the surface the page's choices sit on (the profile sources on the
 * Profile Selection page, the technologies on the Technology Selection page).
 * <p>
 * A class of its own so the stylesheet can name it: the e4 CSS engine matches an element selector against
 * the widget's own class name, and only that reliably reaches a widget of ours. The engine leaves
 * a plain {@link Composite} with the CSS class {@code leftPanel} in the window's white, while the radio
 * buttons on it get the panel colour from their own rule. The panels of the Simulation page are classes
 * of their own as well ({@code AutoPasswordPanel}, {@code CredentialStatusPanel}).
 */
public class WizardLeftPanel extends Composite {

	/**
	 * @param parent the page this panel belongs to
	 * @param style  the SWT style, e.g. {@link org.eclipse.swt.SWT#BORDER}
	 */
	public WizardLeftPanel(Composite parent, int style) {
		super(parent, style);
	}
}
