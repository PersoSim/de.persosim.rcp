package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.checkers.FieldCheckResult.State;

/**
 * Accepts only ICAO-string characters (A-Z and space).
 */
public class IcaoStringChecker implements TextFieldChecker {

	@Override
	public FieldCheckResult check(Text field) {
		if (field.getText().matches("[A-Z ]*")) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult("Only A-Z and ' ' are allowed", State.WARNING);
	}

}
