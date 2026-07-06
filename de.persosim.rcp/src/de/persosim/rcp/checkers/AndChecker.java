package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.checkers.FieldCheckResult.State;

/**
 * Passes only if every delegate checker passes. Returns the first non-OK result.
 */
public class AndChecker implements TextFieldChecker {

	private TextFieldChecker[] checkers;

	public AndChecker(TextFieldChecker... checkers) {
		this.checkers = checkers;
	}

	@Override
	public FieldCheckResult check(Text field) {
		for (TextFieldChecker checker : checkers) {
			FieldCheckResult check = checker.check(field);
			if (check.getState() != State.OK) {
				return check;
			}
		}
		return FieldCheckResult.OK;
	}

}
