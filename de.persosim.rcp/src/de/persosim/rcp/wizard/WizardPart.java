package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.graphics.Font;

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

	    try {
	        FontManager.loadFont(parent.getDisplay());
	    } catch (Exception e) {
	        e.printStackTrace();
	    }

	    ProcessWizard wizard = new ProcessWizard(parent, partService, sync);

	    Font font = FontManager.getFont();

	    if (font != null && !font.isDisposed()) {
	        FontManager.applyFontRecursively(parent, font);
	    }

	    parent.getDisplay().asyncExec(() -> {
	        Font f = FontManager.getFont();
	        if (f != null && !f.isDisposed()) {
	            FontManager.applyFontRecursively(parent, f);
	        }
	    });
	}
}