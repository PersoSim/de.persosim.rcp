package de.persosim.rcp.checkers;

import org.eclipse.swt.widgets.Text;

import de.persosim.rcp.checkers.FieldCheckResult.State;
import de.persosim.simulator.utils.HexString;

/**
 * Accepts only a valid hexadecimal string. Used to validate the Municipality ID (DG18)
 * value, which is displayed and edited as the hex encoding of an octet string.
 */
public class HexChecker implements TextFieldChecker {

	@Override
	public FieldCheckResult check(Text field) {
		try {
			HexString.toByteArray(field.getText());
		} catch (Exception e) {
			return new FieldCheckResult("Not a valid hexadecimal string", State.ERROR);
		}
		return FieldCheckResult.OK;
	}

}
