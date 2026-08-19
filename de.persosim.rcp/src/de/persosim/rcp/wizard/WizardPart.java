package de.persosim.rcp.wizard;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.graphics.Image;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;

public class WizardPart {

    private final EPartService partService;
    private final UISynchronize sync;

    /** The application icon in all shipped sizes. The platform picks what it needs (HiDPI: the double size). */
    private static final int[] ICON_SIZES = { 16, 32, 48, 64, 128, 256 };

    /** Shell icons, held so they can be disposed in {@link #dispose()} (SWT does not own images set on a Shell). */
    private Image[] shellImages = new Image[0];

    @Inject
    public WizardPart(EPartService partService, UISynchronize sync) {
        this.partService = partService;
        this.sync = sync;
    }

    @PostConstruct
    public void createUI(Composite parent) {
        Display display = parent.getDisplay();

        parent.getDisplay().asyncExec(() -> {
            if (!parent.getShell().isDisposed()) {
                // Every size the bundle ships, so the platform (and a HiDPI/Retina display, which asks for
                // the double size) can pick the icon that fits and need not scale one up.
                shellImages = loadShellImages(display);
                if (shellImages.length > 0) {
                    parent.getShell().setImages(shellImages);
                }
            }
        });

        try {
            FontManager.loadFont(display);
        } catch (Exception e) {
            e.printStackTrace();
        }

        new ProcessWizard(parent, partService, sync);

        Font font = FontManager.getFont();
        if (font != null && !font.isDisposed()) {
            FontManager.applyFontRecursively(parent, font);
        }

        refreshLayout(parent);
    }

    /**
     * @param display the display the images belong to
     * @return the application icon in every size the bundle ships, smallest first
     */
    private static Image[] loadShellImages(Display display) {
        List<Image> images = new ArrayList<>();
        for (int size : ICON_SIZES) {
            try (InputStream in = WizardPart.class.getResourceAsStream("/icons/persosim" + size + ".png")) {
                if (in != null) {
                    images.add(new Image(display, in));
                }
            } catch (IOException e) {
                BasicLogger.logException("cannot load the application icon of size " + size, e, LogLevel.WARN);
            }
        }
        return images.toArray(new Image[0]);
    }

    @PreDestroy
    public void dispose() {
        for (Image image : shellImages) {
            if (image != null && !image.isDisposed()) {
                image.dispose();
            }
        }
        shellImages = new Image[0];
        FontManager.dispose();
    }

    private void refreshLayout(Composite parent) {
        if (parent == null || parent.isDisposed()) {
            return;
        }

        sync.asyncExec(() -> {
            if (parent.isDisposed()) {
                return;
            }

            parent.layout(true, true);
            parent.redraw();
            parent.update();

            if (parent.getParent() != null && !parent.getParent().isDisposed()) {
                parent.getParent().layout(true, true);
                parent.getParent().redraw();
                parent.getParent().update();
            }
        });
    }
}