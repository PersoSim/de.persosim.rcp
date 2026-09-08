package de.persosim.rcp.wizard;

import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.Label;

/**
 * Fits a one-line text into the width a label actually got. Two places need it, for the same reason: a
 * profile is named after the document and its holder since 2026-09
 * ({@code nPA_06_H-VON-DREBENBUSCH-DALGOSSEN.perso}), which is long enough to run into whatever sits next
 * to it: the flow bar's next step, or the buttons of the Retrieved Data header. A label neither wraps nor
 * shortens by itself, and its minimum width is the width of its text, so a layout cannot squeeze it either;
 * the text has to be shortened explicitly, with the full text kept in the tooltip.
 */
final class LabelTexts {

	/** What a shortened text ends with. */
	static final String ELLIPSIS = "…";

	private LabelTexts() {
		// static helper
	}

	/**
	 * @param label    the label whose font decides how wide a text is
	 * @param text     the text it should show
	 * @param maxWidth the width it may occupy
	 * @return {@code text} if it fits, otherwise as much of it as fits followed by an ellipsis, or an empty
	 *         string where not even the ellipsis fits
	 */
	static String shortenToWidth(Label label, String text, int maxWidth) {
		if (text == null || text.isEmpty()) {
			return "";
		}
		if (maxWidth <= 0) {
			return text;
		}
		GC gc = new GC(label);
		try {
			gc.setFont(label.getFont());
			if (gc.textExtent(text).x <= maxWidth) {
				return text;
			}
			int fits = text.length();
			while (fits > 0 && gc.textExtent(text.substring(0, fits) + ELLIPSIS).x > maxWidth) {
				fits--;
			}
			return fits == 0 ? "" : text.substring(0, fits) + ELLIPSIS;
		}
		finally {
			gc.dispose();
		}
	}

	/**
	 * Shows as much of {@code fullText} as fits into {@code maxWidth}. The label's text is only set when it
	 * changes, because setting it makes the parent lay out again. The shortened text is the same for the
	 * same width, so the layout settles and does not loop.
	 *
	 * @param label    the label to fill
	 * @param fullText the text it stands for
	 * @param maxWidth the width it may occupy
	 * @return whether the text had to be shortened
	 */
	static boolean showShortened(Label label, String fullText, int maxWidth) {
		String shown = shortenToWidth(label, fullText, maxWidth);
		if (!shown.equals(label.getText())) {
			label.setText(shown);
		}
		return !shown.equals(fullText);
	}
}
