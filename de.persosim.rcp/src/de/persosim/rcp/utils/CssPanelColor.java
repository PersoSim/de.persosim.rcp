package de.persosim.rcp.utils;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.swt.graphics.RGB;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/**
 * The panel background colour, read from the stylesheet so that it is not written a second time in code.
 * <p>
 * The e4 CSS engine styles the widgets of the application window, but not a JFace dialog and not a widget
 * that is coloured before the engine gets to it. The header box, the flow bar and the log dialog are
 * therefore painted programmatically. Taking the value from {@code css/default.css} keeps that code and the
 * stylesheet in sync: the colour is written once, in the rule for {@link #SOURCE_SELECTOR}.
 */
public final class CssPanelColor {

	/** The stylesheet the value is read from, relative to the bundle root. */
	public static final String STYLESHEET = "css/default.css";
	/** The selector whose {@code background-color} is the panel colour. */
	public static final String SOURCE_SELECTOR = "Composite.rightPanel";
	/** Fallback when the stylesheet cannot be read. Matches the current value of the rule. */
	public static final RGB FALLBACK = new RGB(248, 251, 246);

	/** The rule containing the source selector, up to its closing brace. */
	private static final Pattern RULE = Pattern.compile(
			Pattern.quote(SOURCE_SELECTOR) + "[^{}]*\\{([^}]*)\\}", Pattern.CASE_INSENSITIVE);
	private static final Pattern BACKGROUND_COLOR = Pattern.compile(
			"background-color\\s*:\\s*([^;]+);", Pattern.CASE_INSENSITIVE);
	private static final Pattern HEX = Pattern.compile("#([0-9a-fA-F]{6})");
	private static final Pattern RGB_FUNCTION = Pattern.compile(
			"rgb\\s*\\(\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*,\\s*(\\d{1,3})\\s*\\)", Pattern.CASE_INSENSITIVE);

	private CssPanelColor() {
		// utility class
	}

	/**
	 * @return the panel colour as the bundle's stylesheet declares it, or {@link #FALLBACK} if it cannot be
	 *         read (outside OSGi, missing file, changed rule) - logged at WARN, since the two would then look
	 *         different
	 */
	public static RGB read() {
		Bundle bundle = FrameworkUtil.getBundle(CssPanelColor.class);
		URL url = bundle == null ? null : bundle.getEntry(STYLESHEET);
		if (url == null) {
			return fallback("the stylesheet " + STYLESHEET + " was not found");
		}
		try (InputStream in = url.openStream()) {
			RGB colour = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
			return colour == null ? fallback("no colour in the rule for " + SOURCE_SELECTOR) : colour;
		} catch (IOException e) {
			BasicLogger.logException("cannot read " + STYLESHEET + ", using the built-in panel colour", e,
					LogLevel.WARN);
			return FALLBACK;
		}
	}

	/**
	 * @param stylesheet the content of a stylesheet
	 * @return the {@code background-color} of the rule containing {@link #SOURCE_SELECTOR} as
	 *         {@code #rrggbb} or {@code rgb(r,g,b)}, or {@code null} if there is none
	 */
	public static RGB parse(String stylesheet) {
		if (stylesheet == null) {
			return null;
		}
		Matcher rule = RULE.matcher(withoutComments(stylesheet));
		if (!rule.find()) {
			return null;
		}
		Matcher declaration = BACKGROUND_COLOR.matcher(rule.group(1));
		if (!declaration.find()) {
			return null;
		}
		return toRgb(declaration.group(1).trim());
	}

	/** @return the value as an RGB, or {@code null} for a notation this reader does not know */
	private static RGB toRgb(String value) {
		Matcher hex = HEX.matcher(value);
		if (hex.matches()) {
			int packed = Integer.parseInt(hex.group(1), 16);
			return new RGB((packed >> 16) & 0xFF, (packed >> 8) & 0xFF, packed & 0xFF);
		}
		Matcher function = RGB_FUNCTION.matcher(value);
		if (function.matches()) {
			return new RGB(Integer.parseInt(function.group(1)), Integer.parseInt(function.group(2)),
					Integer.parseInt(function.group(3)));
		}
		return null;
	}

	/** Comments are removed first, so a commented-out declaration cannot be picked up. */
	private static String withoutComments(String stylesheet) {
		return stylesheet.replaceAll("(?s)/\\*.*?\\*/", "");
	}

	private static RGB fallback(String reason) {
		BasicLogger.log("Panel colour: " + reason + ", using the built-in value", LogLevel.WARN);
		return FALLBACK;
	}
}
