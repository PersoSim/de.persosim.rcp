package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.checkers.FieldCheckResult.State;

/**
 * Passes if at least one delegate checker passes, otherwise returns the first non-OK result.
 */
public class OrChecker implements TextFieldChecker {

	private TextFieldChecker[] checkers;

	public OrChecker(TextFieldChecker... checkers) {
		this.checkers = checkers;
	}

	@Override
	public FieldCheckResult check(Text field) {
		String firstReason = null;
		State firstState = null;
		for (TextFieldChecker checker : checkers) {
			FieldCheckResult result = checker.check(field);
			if (result.getState() == State.OK) {
				return result;
			}
			if (firstReason == null) {
				firstReason = result.getReason();
				firstState = result.getState();
			}
		}
		if (firstReason == null) {
			return FieldCheckResult.OK;
		}
		return new FieldCheckResult(firstReason, firstState);
	}

}
