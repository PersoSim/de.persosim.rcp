package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.widgets.Composite;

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
		new ProcessWizard(parent, partService, sync);
	}
}