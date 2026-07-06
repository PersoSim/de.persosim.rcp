package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

/**
 * Validates the value entered into an SWT {@link Text} field, used to check the editable
 * "Retrieved Data" fields in the profile-selection wizard.
 */
public interface TextFieldChecker {

	FieldCheckResult check(Text field);

}
