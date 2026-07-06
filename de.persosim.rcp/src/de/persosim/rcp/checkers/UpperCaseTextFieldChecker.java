package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.checkers.FieldCheckResult.State;

/**
 * Warns if the field contains any lowercase letter.
 */
public class UpperCaseTextFieldChecker implements TextFieldChecker {

	@Override
	public FieldCheckResult check(Text field) {
		if (field.getText().matches(".*[a-z].*")) {
			return new FieldCheckResult("Only uppercase letters are allowed", State.WARNING);
		}
		return FieldCheckResult.OK;
	}

}
