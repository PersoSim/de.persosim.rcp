package de.persosim.rcp.wizard;

import static org.globaltester.logging.BasicLogger.logException;

import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;

import org.eclipse.swt.SWT;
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
 */
public class RetrievedDataPanel extends Composite {

	/** Field label texts paired with the data-group FID they read from. */
	private static final String[][] FIELDS = {
			{ "Family Name", OrderedFileList.FID_DG5 },
			{ "Birth Name", OrderedFileList.FID_DG13 },
			{ "Given Name(s)", OrderedFileList.FID_DG4 },
			{ "Academic Title", OrderedFileList.FID_DG7 },
			{ "Date of Birth", OrderedFileList.FID_DG8 },
			{ "Place of Birth", OrderedFileList.FID_DG9 },
			{ "Address", OrderedFileList.FID_DG17 },
			{ "Document Type", OrderedFileList.FID_DG1 },
			{ "Nationality", OrderedFileList.FID_DG10 },
			{ "Religious/\nArtistic Name", OrderedFileList.FID_DG6 },
			{ "Issuing Country", OrderedFileList.FID_DG2 },
			{ "Valid until", OrderedFileList.FID_DG3 } };

	private final Label[] valueLabels = new Label[FIELDS.length];

	public RetrievedDataPanel(Composite parent) {
		super(parent, SWT.BORDER);
		setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");

		GridLayout layout = new GridLayout(3, true);
		layout.horizontalSpacing = 20;
		layout.verticalSpacing = 18;
		layout.marginWidth = 10;
		layout.marginHeight = 12;
		setLayout(layout);

		Label header = new Label(this, SWT.NONE);
		header.setText("Retrieved Data");
		header.setToolTipText("Displayed data read from the selected personalization profile");
		header.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "headerTable");
		GridData headerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		headerData.horizontalSpan = 3;
		header.setLayoutData(headerData);

		for (int i = 0; i < FIELDS.length; i++) {
			valueLabels[i] = createFieldBlock(this, FIELDS[i][0]);
		}
	}

	private Label createFieldBlock(Composite parent, String labelText) {
		Composite fieldComposite = new Composite(parent, SWT.NONE);
		GridData fieldData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		fieldData.widthHint = 180;
		fieldComposite.setLayoutData(fieldData);

		GridLayout fieldLayout = new GridLayout(1, false);
		fieldLayout.marginWidth = 0;
		fieldLayout.marginHeight = 0;
		fieldLayout.verticalSpacing = 12;
		fieldComposite.setLayout(fieldLayout);

		Label lbl = new Label(fieldComposite, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
		lbl.setToolTipText(labelText);

		Label value = new Label(fieldComposite, SWT.WRAP);
		value.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData valueData = new GridData(SWT.BEGINNING, SWT.TOP, false, false);
		valueData.widthHint = 140;
		valueData.minimumWidth = 140;
		value.setLayoutData(valueData);
		return value;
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
			Label value = valueLabels[i];
			if (value == null || value.isDisposed()) {
				continue;
			}
			String content = extractValueOrDefault(getDatagroupContent(perso, FIELDS[i][1], dfApplEID), "---");
			value.setText(content);
			value.setToolTipText(content);
		}
		layout(true, true);
	}

	/** Clears all value fields. */
	public void clear() {
		for (Label value : valueLabels) {
			if (value != null && !value.isDisposed()) {
				value.setText("");
				value.setToolTipText(null);
			}
		}
		layout(true, true);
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
		}
		return new String(tlv.getValueField());
	}
}
