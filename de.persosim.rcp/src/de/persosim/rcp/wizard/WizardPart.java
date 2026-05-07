package de.persosim.rcp.wizard;

import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.swt.widgets.Composite;

import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;

public class WizardPart {

	private final UISynchronize sync;

	@Inject
	public WizardPart(UISynchronize sync) {
		this.sync = sync;
	}

	@PostConstruct
	public void createUI(Composite parent) {
		new ProcessWizard(parent, sync);
	}
}