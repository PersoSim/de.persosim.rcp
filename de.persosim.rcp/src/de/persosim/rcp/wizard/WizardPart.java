package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.swt.widgets.Composite;

import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;

public class WizardPart {

	private EPartService partService;

	@Inject
	public WizardPart(EPartService partService) {
		this.partService = partService;
	}

	@PostConstruct
	public void createUI(Composite parent) {
		new ProcessWizard(parent, partService);
	}
}