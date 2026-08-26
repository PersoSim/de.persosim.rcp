package de.persosim.rcp.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Pins the one rule the colour scheme cannot enforce by itself: the application opens no native dialog.
 * <p>
 * Everything drawn by SWT is reached by the theme: a JFace dialog of any bundle gets the panel surface from
 * the display-wide hooks ({@code ThemeApplier.installDialogStyling}), and a widget built into an open window
 * is styled from the {@code SWT.Skin} event. A native dialog is different: {@code MessageBox},
 * {@code FileDialog}, {@code DirectoryDialog} and their kin are drawn by the operating system, have no widget
 * tree and cannot be coloured at all. They would also show the OS display language, which is why the own
 * {@code PersoSimFileDialog} and {@code ThemedMessageDialog} exist. So the rule has to hold at the source
 * level, and this test enforces it.
 * <p>
 * Excluded from the check: {@code de.persosim.editor} is a standalone application with its own look, and
 * the {@code org.globaltester.*} foundation bundles are not ours (their {@code GtUiHelper} does use native
 * dialogs, and this test also asserts that PersoSim does not reach it).
 */
public class NativeDialogsTest {

	/** The checkout root, seen from the test bundle (that is the working directory of a test run). */
	private static final Path CHECKOUT_ROOT = Path.of("../..");

	/** The bundles that make up the PersoSim RCP. Every dialog the user sees comes from one of them. */
	private static final List<String> PRODUCT_BUNDLES = List.of("de.persosim.rcp/de.persosim.rcp",
			"de.persosim.driver.connector/de.persosim.driver.connector",
			"de.persosim.driver.connector/de.persosim.driver.connector.ui",
			"de.persosim.simulator/de.persosim.simulator", "de.persosim.simulator/de.persosim.simulator.basics",
			"de.persosim.simulator/de.persosim.simulator.ui",
			"de.persosim.simulator/de.persosim.simulator.adapter.socket.ui",
			"de.persosim.remoteifd/de.persosim.remoteifd", "de.persosim.remoteifd/de.persosim.remoteifd.ui");

	/** The dialog classes the operating system draws. None of them may be instantiated. */
	private static final List<String> NATIVE_DIALOGS = List.of("MessageBox", "FileDialog", "DirectoryDialog",
			"ColorDialog", "FontDialog", "PrintDialog");

	/** The bundles that must stay free of SWT and JFace, whatever else they do. */
	private static final List<String> GUI_FREE_BUNDLES = List.of("de.persosim.simulator/de.persosim.simulator",
			"de.persosim.simulator/de.persosim.simulator.basics",
			"de.persosim.simulator/de.persosim.simulator.controller");

	/** No bundle of the product opens a native dialog, since it could be neither themed nor translated. */
	@Test
	public void testTheProductOpensNoNativeDialog() throws IOException {
		List<String> found = new ArrayList<>();
		int checked = 0;
		for (String bundle : PRODUCT_BUNDLES) {
			for (Path source : sources(bundle)) {
				checked++;
				String code = withoutCommentsAndStrings(read(source));
				for (String dialog : NATIVE_DIALOGS) {
					if (code.contains("new " + dialog + "(")) {
						found.add(CHECKOUT_ROOT.relativize(source).normalize() + ": new " + dialog + "(...)");
					}
				}
			}
		}
		assertTrue("no sources found. Is the working directory the test bundle?", checked > 100);
		if (!found.isEmpty()) {
			fail("a native dialog cannot be themed. Use PersoSimFileDialog / ThemedMessageDialog instead of:\n  "
					+ String.join("\n  ", found));
		}
	}

	/**
	 * The core, the shared helpers and the controller stay free of SWT and JFace: the controller is a
	 * headless CLI, and the core is used by tests and by the simulator alone.
	 */
	@Test
	public void testTheCoreStaysGuiFree() throws IOException {
		List<String> found = new ArrayList<>();
		for (String bundle : GUI_FREE_BUNDLES) {
			for (Path source : sources(bundle)) {
				String code = withoutCommentsAndStrings(read(source));
				if (code.contains("org.eclipse.swt") || code.contains("org.eclipse.jface")) {
					found.add(CHECKOUT_ROOT.relativize(source).normalize().toString());
				}
			}
		}
		assertEquals("these bundles must not depend on a GUI toolkit: " + found, List.of(), found);
	}

	/**
	 * The foundation's {@code GtUiHelper} opens native dialogs, so the rule above only holds as long as
	 * PersoSim does not use it. This test asserts that. If PersoSim ever uses it, the OS dialogs of that
	 * helper appear again.
	 */
	@Test
	public void testTheFoundationsNativeHelperIsNotUsed() throws IOException {
		List<String> users = new ArrayList<>();
		for (String bundle : PRODUCT_BUNDLES) {
			for (Path source : sources(bundle)) {
				if (withoutCommentsAndStrings(read(source)).contains("GtUiHelper")) {
					users.add(CHECKOUT_ROOT.relativize(source).normalize().toString());
				}
			}
		}
		assertEquals("GtUiHelper opens native dialogs (MessageBox, FileDialog, DirectoryDialog): " + users,
				List.of(), users);
	}

	/** @return every Java source of that bundle, empty if the bundle has no source folder */
	private static List<Path> sources(String bundle) throws IOException {
		Path src = CHECKOUT_ROOT.resolve(bundle).resolve("src");
		if (!Files.isDirectory(src)) {
			return List.of();
		}
		try (Stream<Path> files = Files.walk(src)) {
			return files.filter(file -> file.getFileName().toString().endsWith(".java")).sorted().toList();
		}
	}

	private static String read(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8);
	}

	/**
	 * @param source a Java source
	 * @return it without comments and string literals, so a class name mentioned in a comment (or in a
	 *         message text) is not taken for a call
	 */
	private static String withoutCommentsAndStrings(String source) {
		// A single pass, not a regular expression: the obvious pattern for a string literal
		// ("(\\.|[^"\\])*") backtracks catastrophically and blew the stack on the longer sources here.
		StringBuilder code = new StringBuilder(source.length());
		int at = 0;
		while (at < source.length()) {
			char current = source.charAt(at);
			char next = at + 1 < source.length() ? source.charAt(at + 1) : '\0';
			if (current == '/' && next == '*') {
				int end = source.indexOf("*/", at + 2);
				at = end < 0 ? source.length() : end + 2;
			} else if (current == '/' && next == '/') {
				int end = source.indexOf('\n', at);
				at = end < 0 ? source.length() : end;
			} else if (current == '"' || current == '\'') {
				at = skipLiteral(source, at, current);
			} else {
				code.append(current);
				at++;
			}
		}
		return code.toString();
	}

	/**
	 * @param source the whole source
	 * @param start  the index of the opening quote
	 * @param quote  the quote character
	 * @return the index just after the literal (escapes honoured)
	 */
	private static int skipLiteral(String source, int start, char quote) {
		int at = start + 1;
		while (at < source.length()) {
			char current = source.charAt(at);
			if (current == '\\') {
				at += 2;
			} else if (current == quote || current == '\n') {
				return at + 1;
			} else {
				at++;
			}
		}
		return at;
	}
}
