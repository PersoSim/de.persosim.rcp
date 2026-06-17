package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Display;

import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;

public class WizardPart {

	private final EPartService partService;
	private final UISynchronize sync;

	@Inject
	public WizardPart(EPartService partService, UISynchronize sync) {
		this.partService = partService;
		this.sync = sync;
	}
	
	@PostConstruct
	public void createUI(Composite parent) {

	    Display display = parent.getDisplay();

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

	    Composite root = parent;
	    while (root.getParent() != null && !root.getParent().isDisposed()) {
	        root = root.getParent();
	    }

	    root.layout(true, true);
	    root.redraw();
	    root.update();
	}
}