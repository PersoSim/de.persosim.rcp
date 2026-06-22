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
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class FontManager {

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

            FontData fd = new FontData("Atkinson Hyperlegible", 11, SWT.NORMAL);
            customFont = new Font(display, fd);

            System.out.println("Font loaded successfully");

        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static Font getFont() {
        return customFont;
    }

    public static void applyFontRecursively(Control control, Font font) {
        if (control == null || control.isDisposed() || font == null || font.isDisposed()) {
            return;
        }

        control.setFont(font);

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