package de.persosim.rcp.wizard;

import java.util.function.Consumer;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

import de.persosim.simulator.perso.Personalization;

/**
 * Container used on the Profile Selection and Simulation pages. It stacks the {@link EIDPanel}
 * (the eID data groups read from a personalization) on top and the {@link CredentialPanel}
 * (PIN/CAN/PUK values and retry counters) below it.
 * <p>
 * Both panels live inside a single {@link ScrolledComposite}, so one shared vertical scrollbar
 * covers all elements of both panels and they appear as one large panel. The public API delegates
 * to the embedded {@link EIDPanel}; {@link #update(Personalization)} and {@link #clear()}
 * additionally refresh/clear the credential panel so both always reflect the same profile.
 */
public class RetrievedDataPanel extends Composite {

	private final ScrolledComposite scroll;
	private final Composite content;
	private final EIDPanel eidPanel;
	private final CredentialPanel credentialPanel;

	/**
	 * @param parent         the parent composite
	 * @param showEditButton whether the eID panel shows an "Edit" button (making the fields
	 *                       editable). When {@code false} the panel is view-only.
	 */
	public RetrievedDataPanel(Composite parent, boolean showEditButton) {
		super(parent, SWT.BORDER);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout panelLayout = new GridLayout(1, false);
		panelLayout.marginWidth = 0;
		panelLayout.marginHeight = 0;
		panelLayout.verticalSpacing = 0;
		setLayout(panelLayout);

		scroll = new ScrolledComposite(this, SWT.H_SCROLL | SWT.V_SCROLL);
		scroll.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		scroll.setExpandHorizontal(true);
		scroll.setExpandVertical(true);

		// Shared scroll content: the eID panel on top, the credential panel below, both without
		// their own scrollbar, so the single scrollbar of this container governs all elements.
		content = new Composite(scroll, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout contentLayout = new GridLayout(1, false);
		contentLayout.marginWidth = 0;
		contentLayout.marginHeight = 0;
		contentLayout.verticalSpacing = 6;
		content.setLayout(contentLayout);

		eidPanel = new EIDPanel(content, showEditButton);
		eidPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		// When the eID panel's height changes (edit mode, growing fields, warnings, place panel),
		// re-layout the shared content and recompute the scrollbar.
		eidPanel.setLayoutListener(this::refreshScrollMinSize);

		// Black horizontal line separating the two panels. A Canvas with an explicit paint keeps it
		// black regardless of the active e4 CSS theme.
		Canvas divider = new Canvas(content, SWT.NONE);
		GridData dividerData = new GridData(SWT.FILL, SWT.TOP, true, false);
		dividerData.heightHint = 2;
		divider.setLayoutData(dividerData);
		divider.addPaintListener(e -> {
			e.gc.setBackground(e.display.getSystemColor(SWT.COLOR_BLACK));
			e.gc.fillRectangle(divider.getClientArea());
		});

		credentialPanel = new CredentialPanel(content, SWT.NONE);
		credentialPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		scroll.setContent(content);
		scroll.addListener(SWT.Resize, e -> refreshScrollMinSize());
		refreshScrollMinSize();
	}

	/**
	 * Re-lays the shared scroll content out and recomputes the scrollable size so the single
	 * scrollbar appears whenever the combined content does not fit the visible area.
	 */
	private void refreshScrollMinSize() {
		if (scroll == null || scroll.isDisposed()) {
			return;
		}
		content.layout(true, true);
		scroll.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
	}

	/**
	 * Fills the eID data groups and the credential panel with the data of the given
	 * personalization. A {@code null} personalization clears both.
	 *
	 * @param perso the personalization to display, or {@code null}
	 */
	public void update(Personalization perso) {
		eidPanel.update(perso);
		credentialPanel.update(perso);
		refreshScrollMinSize();
	}

	/** Clears the eID data groups and the credential panel. */
	public void clear() {
		eidPanel.clear();
		credentialPanel.update(null);
		refreshScrollMinSize();
	}

	/**
	 * Sets the profile file name shown in the eID panel's header.
	 *
	 * @param name the profile file name, or {@code null}
	 */
	public void setProfileName(String name) {
		eidPanel.setProfileName(name);
	}

	/**
	 * Registers a callback invoked with the new edit state whenever edit mode is toggled.
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setEditListener(Consumer<Boolean> listener) {
		eidPanel.setEditListener(listener);
	}

	/**
	 * Registers a callback invoked with the chosen target path when the user confirms saving the
	 * changed data on "Done".
	 *
	 * @param handler the callback, or {@code null} to clear it
	 */
	public void setSaveHandler(Consumer<String> handler) {
		eidPanel.setSaveHandler(handler);
	}

	/** @return {@code true} if at least one eID value has been changed since it was loaded. */
	public boolean isDirty() {
		return eidPanel.isDirty();
	}
}
