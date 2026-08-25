package de.persosim.rcp.wizard;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.util.Enumeration;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

import de.persosim.driver.connector.ui.theme.ThemeApplier;
import de.persosim.simulator.log.PersoSimLogTags;

import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class FontManager {

    /** Typeface (as registered from the bundled TTF) applied to all controls. */
    private static final String FONT_FAMILY = "Atkinson Hyperlegible";

    private static Font customFont;

    private FontManager() {}

    public static void loadFont(Display display) {

        if (customFont != null && !customFont.isDisposed()) {
            return;
        }

        try {
            Bundle bundle = FrameworkUtil.getBundle(FontManager.class);

            Enumeration<URL> entries =
                bundle.findEntries("font/Atkinson_Hyperlegible", "*.ttf", true);

            if (entries == null || !entries.hasMoreElements()) {
                throw new RuntimeException("No fonts found");
            }

            while (entries.hasMoreElements()) {

                URL fontUrl = entries.nextElement();

                File tempFile = File.createTempFile("rcp-font-", ".ttf");
                tempFile.deleteOnExit();

                try (InputStream is = fontUrl.openStream()) {
                    Files.copy(is, tempFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }

                boolean ok = display.loadFont(tempFile.getAbsolutePath());

                if (!ok) {
                    throw new RuntimeException("Font could not be loaded by SWT");
                }
            }

            FontData fd = new FontData(FONT_FAMILY, 11, SWT.NORMAL);
            customFont = new Font(display, fd);

    		BasicLogger.log("Font loaded successfully", LogLevel.DEBUG, new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.SYSTEM_TAG_ID));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static Font getFont() {
        return customFont;
    }

    public static void applyFontRecursively(Control control, Font font) {
        if (control == null || control.isDisposed()) {
            return;
        }

        // Keep the size and style that the CSS file assigned to each control, but
        // switch the typeface to the bundled Atkinson Hyperlegible font. This keeps
        // the CSS file as the single source of truth for font sizes while every
        // control still gets the desired font appearance from the TTF.
        Font currentFont = control.getFont();
        if (currentFont != null && !currentFont.isDisposed()) {
            FontData[] fontData = currentFont.getFontData();
            boolean needsUpdate = false;
            for (FontData fd : fontData) {
                if (!FONT_FAMILY.equals(fd.getName())) {
                    fd.setName(FONT_FAMILY); // keep height (CSS size) and style
                    needsUpdate = true;
                }
            }
            if (needsUpdate) {
                Font themedFont = new Font(control.getDisplay(), fontData);
                control.setFont(themedFont);
                // Ours, so a scheme change keeps it (the engine's fonts are taken off before the switch).
                ThemeApplier.markOwnFont(control, themedFont);
                control.addDisposeListener(e -> {
                    if (!themedFont.isDisposed()) {
                        themedFont.dispose();
                    }
                });
            }
        }

        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                applyFontRecursively(child, font);
            }
        }
    }

    public static void dispose() {
        if (customFont != null && !customFont.isDisposed()) {
            customFont.dispose();
            customFont = null;
        }
    }
}