package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;
import org.globaltester.logging.tags.LogTag;

import de.persosim.simulator.cardobjects.CardObjectIdentifier;
import de.persosim.simulator.cardobjects.DedicatedFileIdentifier;
import de.persosim.simulator.cardobjects.ElementaryFile;
import de.persosim.simulator.cardobjects.FileIdentifier;
import de.persosim.simulator.exception.AccessDeniedException;
import de.persosim.simulator.log.PersoSimLogTags;
import de.persosim.simulator.perso.DefaultPersonalization;
import de.persosim.simulator.perso.Personalization;
import de.persosim.simulator.perso.export.OrderedFileList;
import de.persosim.simulator.platform.PersonalizationHelper;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.utils.HexString;

/**
 * Reusable "Retrieved Data" widget showing the data groups read from a
 * personalization profile. Used on both the Profile Selection and Simulation
 * pages so the two look identical and can be placed at the same position
 * (avoiding visual jumps when switching pages).
 * <p>
 * The whole content is wrapped in a scrolling {@link ScrolledComposite} so all
 * fields stay reachable even when the panel is smaller than the content. In
 * addition, each single value wraps at its width and gets its own vertical
 * scrollbar once it needs more than {@link #MIN_VISIBLE_LINES} lines (and a
 * horizontal one only for content that cannot be wrapped).
 */
public class RetrievedDataPanel extends Composite {

	/** Width of a single value block. */
	private static final int VALUE_WIDTH = 140;
	/** Width of a whole field block (header + value). */
	private static final int FIELD_WIDTH = 180;
	/** Minimum number of text lines that fit before a vertical scrollbar appears. */
	private static final int MIN_VISIBLE_LINES = 3;
	/** Reserved thickness for a scrollbar so content is never clipped by it. */
	private static final int SCROLLBAR_SIZE = 18;

	/** Field label texts paired with the data-group FID they read from. */
	private static final String[][] FIELDS = {
			{ "Family Name [DG5]", OrderedFileList.FID_DG5 },
			{ "Birth Name [DG13]", OrderedFileList.FID_DG13 },
			{ "Given Name(s) [DG4]", OrderedFileList.FID_DG4 },
			{ "Doctoral Degree [DG7]", OrderedFileList.FID_DG7 },
			{ "Date of Birth [DG8]", OrderedFileList.FID_DG8 },
			{ "Place of Birth [DG9]", OrderedFileList.FID_DG9 },
			{ "Address [DG17]", OrderedFileList.FID_DG17 },
			{ "Document Type [DG1]", OrderedFileList.FID_DG1 },
			{ "Nationality [DG10]", OrderedFileList.FID_DG10 },
			{ "Religious/\nArtistic Name [DG6]", OrderedFileList.FID_DG6 },
			{ "Issuing Country [DG2]", OrderedFileList.FID_DG2 },
			{ "Valid until [DG3]", OrderedFileList.FID_DG3 },
			{ "Municipality ID [DG18]", OrderedFileList.FID_DG18 } };

	private final Label[] valueLabels = new Label[FIELDS.length];
	private final ScrolledComposite[] valueScrolls = new ScrolledComposite[FIELDS.length];

	private final ScrolledComposite scroll;
	private final Composite content;

	public RetrievedDataPanel(Composite parent) {
		super(parent, SWT.BORDER);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		setLayout(new FillLayout());

		scroll = new ScrolledComposite(this, SWT.H_SCROLL | SWT.V_SCROLL);
		scroll.setExpandHorizontal(true);
		scroll.setExpandVertical(true);

		content = new Composite(scroll, SWT.NONE);
		content.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout layout = new GridLayout(3, true);
		// Minimal spacing so more fits before scrollbars are needed.
		layout.horizontalSpacing = 8;
		layout.verticalSpacing = 6;
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		content.setLayout(layout);

		Label header = new Label(content, SWT.NONE);
		header.setText("Retrieved Data");
		header.setToolTipText("Displayed data read from the selected personalization profile");
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");
		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerData.horizontalSpan = 3;
		header.setLayoutData(headerData);

		for (int i = 0; i < FIELDS.length; i++) {
			createFieldBlock(content, FIELDS[i][0], i);
		}

		scroll.setContent(content);
		scroll.addListener(SWT.Resize, e -> refreshScrollMinSize());
		// Initialise the per-field heights (and the scroll size) for the empty state.
		clear();
	}

	private void createFieldBlock(Composite parent, String labelText, int index) {
		Composite fieldComposite = new Composite(parent, SWT.NONE);
		GridData fieldData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		fieldData.widthHint = FIELD_WIDTH;
		fieldComposite.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 0;
		fieldLayout.marginHeight = 0;
		fieldLayout.verticalSpacing = 3;
		fieldComposite.setLayout(fieldLayout);

		Label lbl = new Label(fieldComposite, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
		lbl.setToolTipText(labelText);

		// Each value sits in its own scroller: it wraps at VALUE_WIDTH and shows a
		// vertical scrollbar once it needs more than MIN_VISIBLE_LINES lines. A
		// horizontal scrollbar only appears for content that cannot be wrapped.
		ScrolledComposite valueScroll = new ScrolledComposite(fieldComposite, SWT.H_SCROLL | SWT.V_SCROLL);
		GridData valueScrollData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		valueScrollData.widthHint = VALUE_WIDTH;
		valueScroll.setLayoutData(valueScrollData);
		valueScroll.setExpandHorizontal(true);
		valueScroll.setExpandVertical(true);

		Label value = new Label(valueScroll, SWT.WRAP);
		value.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		valueScroll.setContent(value);

		valueScrolls[index] = valueScroll;
		valueLabels[index] = value;
	}

	/**
	 * Fills the fields with the data groups read from the given personalization.
	 * A {@code null} personalization clears all fields.
	 *
	 * @param perso the personalization to display, or {@code null}
	 */
	public void update(Personalization perso) {
		if (perso == null) {
			clear();
			return;
		}
		DedicatedFileIdentifier dfApplEID = new DedicatedFileIdentifier(
				HexString.toByteArray(DefaultPersonalization.AID_EID));
		for (int i = 0; i < valueLabels.length; i++) {
			setFieldValue(i, extractValueOrDefault(getDatagroupContent(perso, FIELDS[i][1], dfApplEID), "---"));
		}
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/** Clears all value fields. */
	public void clear() {
		for (int i = 0; i < valueLabels.length; i++) {
			setFieldValue(i, "");
		}
		content.layout(true, true);
		refreshScrollMinSize();
	}

	/**
	 * Sets a single field's value and adjusts its scroller: the value wraps at
	 * VALUE_WIDTH and grows over multiple lines. At least {@link #MIN_VISIBLE_LINES}
	 * lines are shown before a vertical scrollbar appears. A horizontal scrollbar is
	 * only used for content that cannot be wrapped (e.g. a single very long token).
	 */
	private void setFieldValue(int index, String text) {
		Label value = valueLabels[index];
		ScrolledComposite valueScroll = valueScrolls[index];
		if (value == null || value.isDisposed()) {
			return;
		}
		value.setText(text);
		value.setToolTipText(text.isEmpty() ? null : text);

		// Wrap the value at VALUE_WIDTH and take the resulting (wrapped) size as natural.
		Point natural = value.computeSize(VALUE_WIDTH, SWT.DEFAULT);
		valueScroll.setMinSize(natural);

		int maxHeight = maxVisibleHeight(value);
		boolean needsHorizontal = natural.x > VALUE_WIDTH;
		boolean needsVertical = natural.y > maxHeight;
		GridData gd = (GridData) valueScroll.getLayoutData();
		// Reserve room for whichever scrollbar appears so the value is never clipped
		// (the scrollbar sits in the reserved space, next to the full-size content).
		gd.widthHint = VALUE_WIDTH + (needsVertical ? SCROLLBAR_SIZE : 0);
		gd.heightHint = Math.min(natural.y, maxHeight) + (needsHorizontal ? SCROLLBAR_SIZE : 0);
	}

	/**
	 * @return the height that shows {@link #MIN_VISIBLE_LINES} lines of the value's
	 *         font (plus a little padding), i.e. the point where the vertical
	 *         scrollbar starts.
	 */
	private int maxVisibleHeight(Label value) {
		GC gc = new GC(value);
		int lineHeight = gc.getFontMetrics().getHeight();
		gc.dispose();
		return lineHeight * MIN_VISIBLE_LINES + 6;
	}

	/**
	 * Recomputes the scrollable content size so the panel-level vertical scrollbar
	 * appears whenever the content is taller than the visible area.
	 */
	private void refreshScrollMinSize() {
		if (scroll == null || scroll.isDisposed()) {
			return;
		}
		// Use the content's natural size so the panel shows a horizontal and/or vertical
		// scrollbar whenever the content does not fully fit the visible area. Nothing is
		// clipped because everything stays reachable by scrolling.
		scroll.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
	}

	private String extractValueOrDefault(String value, String defaultValue) {
		return value == null || value.isBlank() ? defaultValue : value;
	}

	private String getDatagroupContent(Personalization perso, String fidAsString, CardObjectIdentifier dfParent) {
		String dgContent = null;
		try {
			ElementaryFile ef = PersonalizationHelper.getElementaryFileFromPerso(perso,
					new FileIdentifier(HexString.toByteArray(fidAsString)).getFileIdentifier(), dfParent);
			if (ef == null) {
				return null;
			}
			TlvDataObject obj = TlvDataObjectFactory.createTLVDataObject(ef.getContent());
			StringJoiner joiner = new StringJoiner(", ");
			extractPrimitiveStrings(joiner, obj);
			dgContent = joiner.toString();
		} catch (AccessDeniedException e) {
			logException(e.getMessage(), e, LogLevel.ERROR,
					new LogTag(BasicLogger.LOG_TAG_TAG_ID, PersoSimLogTags.PERSO_TAG_ID));
		}
		return dgContent;
	}

	private void extractPrimitiveStrings(StringJoiner joiner, TlvDataObject data) {
		if (data instanceof PrimitiveTlvDataObject primitiveData) {
			joiner.add(getStringFromTlv(primitiveData));
		} else if (data instanceof ConstructedTlvDataObject constructedData) {
			for (TlvDataObject current : constructedData.getTlvDataObjectContainer().getTlvObjects()) {
				extractPrimitiveStrings(joiner, current);
			}
		}
	}

	private String getStringFromTlv(PrimitiveTlvDataObject tlv) {
		if (tlv.getTlvTag().equals(TlvConstants.TAG_IA5_STRING) || tlv.getTlvTag().equals(TlvConstants.TAG_PRINTABLE_STRING)
				|| tlv.getTlvTag().equals(TlvConstants.TAG_NUMERIC_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.US_ASCII);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_UTF8_STRING)) {
			return new String(tlv.getValueField(), StandardCharsets.UTF_8);
		} else if (tlv.getTlvTag().equals(TlvConstants.TAG_OCTET_STRING)) {
	        return bytesToHex(tlv.getValueField());
	    }
	    return new String(tlv.getValueField());
	}

	private String bytesToHex(byte[] bytes) {
	    StringBuilder sb = new StringBuilder(bytes.length * 2);
	    for (byte b : bytes) {
	        sb.append(String.format("%02X", b));
	    }
	    return sb.toString();
	}
}