package de.persosim.rcp.wizard;

import java.io.IOException;
import java.io.InputStream;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.graphics.Image;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;

public class WizardPart {

    private final EPartService partService;
    private final UISynchronize sync;

    /** Shell icon, held to be disposed in {@link #dispose()} (SWT does not own images set via Shell.setImage). */
    private Image shellImage;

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
                try (InputStream in = getClass().getResourceAsStream(
                        "/icons/PersoSim_Logo_48_white-background.png")) {
                    shellImage = new Image(display, in);
                    parent.getShell().setImage(shellImage);
                } catch (IOException e) {
                    e.printStackTrace();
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

    @PreDestroy
    public void dispose() {
        if (shellImage != null && !shellImage.isDisposed()) {
            shellImage.dispose();
            shellImage = null;
        }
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