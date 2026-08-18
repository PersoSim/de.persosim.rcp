package de.persosim.rcp.wizard;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import de.persosim.simulator.checkers.AndChecker;
import de.persosim.simulator.checkers.Din91379CharacterSet;
import de.persosim.simulator.checkers.Din91379Checker;
import de.persosim.simulator.checkers.FieldCheckResult;
import de.persosim.simulator.checkers.LengthChecker;
import de.persosim.simulator.checkers.OrChecker;
import de.persosim.simulator.checkers.ValueChecker;
import de.persosim.simulator.checkers.UpperCaseChecker;
import de.persosim.simulator.tlv.ConstructedTlvDataObject;
import de.persosim.simulator.tlv.PrimitiveTlvDataObject;
import de.persosim.simulator.tlv.TlvConstants;
import de.persosim.simulator.tlv.TlvDataObject;
import de.persosim.simulator.tlv.TlvDataObjectFactory;
import de.persosim.simulator.tlv.TlvTag;
import de.persosim.simulator.utils.HexString;

/**
 * Own editing area for the eID "Normal Place of Residence" (DG17), used inside
 * {@link RetrievedDataPanel} in place of the generic single-line address field.
 * <p>
 * It renders the structured place as separate fields (Straße, Stadt, Bundesland
 * oder Region, Ländercode, PLZ) plus two checkboxes that switch the underlying
 * DG17 variant:
 * <ul>
 * <li>FreeTextPlace: the place is a single free-text string
 * ({@code A1}), and the structured fields are replaced by one free-text field.</li>
 * <li>NO PLACE INFO: the place carries no information
 * ({@code A2}), and all inputs are disabled.</li>
 * <li>neither checked: the structured form ({@code SEQUENCE} with
 * {@code AA} to {@code AE}).</li>
 * </ul>
 * The two checkboxes are mutually exclusive.
 * <p>
 * The panel reads and writes the raw DG17 elementary-file content (the
 * {@code 0x71} wrapper around either a single {@code GeneralPlace} or a
 * {@code SET OF GeneralPlace}). When the DG17 holds several places only the
 * first is edited here, and the remaining ones are preserved unchanged.
 */
public class PlaceEditPanel extends Composite {

	/** DG17 elementary-file wrapper tag (0x60 + 17). */
	private static final TlvTag TAG_DG17 = new TlvTag((byte) 0x71);
	/** Fixed text written into the {@code A2} "no place info" variant when persisted to a file. */
	private static final String NO_PLACE_INFO_MARKER = "keine Wohnung in Deutschland";

	private static final int FIELD_WIDTH = 110;
	private static final int SHORT_FIELD_WIDTH = 60;

	/** The titled frame around the place inputs. Its title is the field label (+ " *" while changed). */
	private Group frame;
	private final String headerText;

	private Button freeTextCheck;
	private Button noInfoCheck;

	private Composite structuredRow;
	private Text streetField;
	private Text cityField;
	private Text regionField;
	private Text countryField;
	private Text zipField;

	private Composite freeTextRow;
	private Text freeTextField;

	/** Suppresses change notifications while values are set programmatically. */
	private boolean updating;
	/** {@code true} once the panel is in edit mode (fields editable). */
	private boolean editable;

	/**
	 * The place content as it was when the profile was loaded (normalised via {@link #getContent()}),
	 * or {@code null} before the first load. Dirtiness is judged by comparing the current content
	 * against this start state.
	 */
	private byte[] baselineContent;
	/** Whether the loaded DG17 wrapped a {@code SET OF} places. */
	private boolean isSet;
	/** The other places of a {@code SET OF} DG17 (all but the first), preserved on write-back. */
	private final List<TlvDataObject> otherSetPlaces = new ArrayList<>();

	/** Notified whenever the user changes a value (so the host can track its dirty state). */
	private Runnable changeListener;

	/** Separator used to join/split the structured fields into/from the free-text field (space + comma). */
	private static final String FREE_TEXT_SEPARATOR = " ,";
	/** Number of commas a valid free-text place must contain to be split back into the five fields. */
	private static final int EXPECTED_COMMAS = 4;
	// The "discard" button is index 0 and "use old values" index 1, so that closing the dialog with
	// ESC (which returns the CANCEL code, 1) falls through to the safe "keep the old values" branch.
	/** {@link #openMappingWarning()} result: discard everything and clear the fields. */
	private static final int DISCARD_VALUES = 0;
	/** {@link #openMappingWarning()} result: reuse the remembered structured values. */
	private static final int USE_OLD_VALUES = 1;

	/**
	 * The last structured field values (street, city, region, country, zip) remembered before the
	 * place switched to the free-text or "no place info" variant, so they can be restored. Never
	 * {@code null}, and entries default to {@code ""}.
	 */
	private final String[] structuredMemento = { "", "", "", "", "" };

	/** The input fields that carry a {@link ValueChecker}, with their warning label. */
	private final List<ValidatedField> validatedFields = new ArrayList<>();

	/** An input field together with the checker that validates it and the label showing the reason. */
	private static final class ValidatedField {
		private final Text field;
		private final ValueChecker checker;
		private final Label warning;

		private ValidatedField(Text field, ValueChecker checker, Label warning) {
			this.field = field;
			this.checker = checker;
			this.warning = warning;
		}
	}

	/**
	 * @param parent    the parent composite
	 * @param labelText the block header shown above the place inputs
	 */
	public PlaceEditPanel(Composite parent, String labelText) {
		super(parent, SWT.NONE);
		this.headerText = labelText == null ? "" : labelText;
		createContents();
		updateEnablement();
	}

	private void createContents() {
		GridLayout outerLayout = new GridLayout(1, false);
		outerLayout.marginWidth = 0;
		outerLayout.marginHeight = 0;
		setLayout(outerLayout);

		// Frame the place inputs as a titled Group (title = field label, e.g. "DG17: Address"),
		// consistent with the individual eID field groups.
		frame = new Group(this, SWT.NONE);
		frame.setText(headerText.replace("\n", " "));
		frame.setToolTipText(headerText.replace("\n", " "));
		// The Address (DG17) frame is a field-level frame, so its title is not bold.
		frame.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldTitle");
		frame.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 6;
		layout.marginHeight = 6;
		layout.verticalSpacing = 4;
		frame.setLayout(layout);

		Composite checkRow = new Composite(frame, SWT.NONE);
		checkRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout checkLayout = new GridLayout(2, false);
		checkLayout.marginWidth = 0;
		checkLayout.marginHeight = 0;
		checkLayout.horizontalSpacing = 16;
		checkRow.setLayout(checkLayout);
		checkRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		freeTextCheck = new Button(checkRow, SWT.CHECK);
		freeTextCheck.setText("Free Text Place");
		freeTextCheck.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		freeTextCheck.addListener(SWT.Selection, e -> onFreeTextToggled());

		noInfoCheck = new Button(checkRow, SWT.CHECK);
		noInfoCheck.setText("NO PLACE INFO");
		noInfoCheck.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		noInfoCheck.addListener(SWT.Selection, e -> onNoInfoToggled());

		structuredRow = new Composite(frame, SWT.NONE);
		structuredRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout structuredLayout = new GridLayout(5, false);
		structuredLayout.marginWidth = 0;
		structuredLayout.marginHeight = 0;
		structuredLayout.horizontalSpacing = 8;
		structuredRow.setLayout(structuredLayout);
		structuredRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

		streetField = createField(structuredRow, "Street", FIELD_WIDTH, true, withCharacterSet(new UpperCaseChecker()));
		cityField = createField(structuredRow, "City", FIELD_WIDTH, true, withCharacterSet(new UpperCaseChecker()));
		regionField = createField(structuredRow, "State or Region", FIELD_WIDTH, true,
				withCharacterSet(new UpperCaseChecker()));
		// Country code: a 1- or 3-character code, uppercase
		countryField = createField(structuredRow, "Country Code", SHORT_FIELD_WIDTH, false,
				withCharacterSet(new OrChecker(new UpperCaseChecker(), new LengthChecker(1, 1), new LengthChecker(3, 3)
						)));
		zipField = createField(structuredRow, "ZIP Code", SHORT_FIELD_WIDTH, false,
				withCharacterSet(new UpperCaseChecker()));

		freeTextRow = new Composite(frame, SWT.NONE);
		freeTextRow.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout freeTextLayout = new GridLayout(1, false);
		freeTextLayout.marginWidth = 0;
		freeTextLayout.marginHeight = 0;
		freeTextRow.setLayout(freeTextLayout);
		GridData freeTextRowData = new GridData(SWT.FILL, SWT.TOP, true, false);
		freeTextRowData.exclude = true;
		freeTextRow.setLayoutData(freeTextRowData);
		freeTextRow.setVisible(false);

		freeTextField = createField(freeTextRow, "Free Text", 3 * FIELD_WIDTH, true,
				withCharacterSet(new UpperCaseChecker()));
	}

	/**
	 * Appends the character-set check of the Address (DG17) to a field's own checker: the XhD schema of
	 * BSI TR-03123 part 3 prescribes datatype B here. It comes last, so a length or case finding (the
	 * more concrete one) is reported first.
	 *
	 * @param checker the field's own checker
	 * @return both checks, the character set last
	 */
	private static ValueChecker withCharacterSet(ValueChecker checker) {
		return new AndChecker(checker, new Din91379Checker(Din91379CharacterSet.B));
	}

	/**
	 * Creates a labelled text field (label above the input) inside the given row, with a validation
	 * message below it driven by the given {@link ValueChecker}
	 */
	private Text createField(Composite parent, String labelText, int width, boolean grab, ValueChecker checker) {
		Composite cell = new Composite(parent, SWT.NONE);
		cell.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "rightPanel");
		GridLayout cellLayout = new GridLayout(1, false);
		cellLayout.marginWidth = 0;
		cellLayout.marginHeight = 0;
		cellLayout.verticalSpacing = 3;
		cell.setLayout(cellLayout);
		cell.setLayoutData(new GridData(SWT.FILL, SWT.TOP, grab, false));

		Label lbl = new Label(cell, SWT.NONE);
		lbl.setText(labelText);
		lbl.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldHeader");
		lbl.setToolTipText(labelText);
		lbl.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));

		Text field = new Text(cell, SWT.BORDER);
		field.setData(ProcessWizard.ORG_ECLIPSE_E4_UI_CSS_CSS_CLASS_NAME, "fieldValue");
		GridData fieldData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		fieldData.widthHint = width;
		field.setLayoutData(fieldData);
		field.addListener(SWT.Modify, e -> onUserEdit());

		// Validation message, shown below the field only while its checker rejects the input.
		Label warning = new Label(cell, SWT.WRAP);
		warning.setForeground(getDisplay().getSystemColor(SWT.COLOR_RED));
		GridData warningData = new GridData(SWT.FILL, SWT.TOP, true, false);
		warningData.widthHint = width;
		warningData.exclude = true;
		warning.setLayoutData(warningData);
		warning.setVisible(false);
		if (checker != null) {
			validatedFields.add(new ValidatedField(field, checker, warning));
		}
		return field;
	}

	/**
	 * Registers a callback invoked whenever the user changes a value (checkbox or field),
	 * so the surrounding panel can update its dirty state and re-layout.
	 *
	 * @param listener the callback, or {@code null} to clear it
	 */
	public void setChangeListener(Runnable listener) {
		this.changeListener = listener;
	}

	/** @return {@code true} while the structured place form is active (not free-text and not "no place info"). */
	private boolean isStructured() {
		boolean freeText = freeTextCheck != null && !freeTextCheck.isDisposed() && freeTextCheck.getSelection();
		boolean noInfo = noInfoCheck != null && !noInfoCheck.isDisposed() && noInfoCheck.getSelection();
		return !freeText && !noInfo;
	}

	/** @return the structured country code (ICAO/DG17), or "" if not in structured mode. */
	public String getCountryCode() {
		return isStructured() && countryField != null && !countryField.isDisposed() ? countryField.getText().trim() : "";
	}

	/** @return the structured ZIP code, or "" if not in structured mode. */
	public String getZipCode() {
		return isStructured() && zipField != null && !zipField.isDisposed() ? zipField.getText().trim() : "";
	}

	/**
	 * Loads the DG17 elementary-file content into the fields and adopts it as the change
	 * baseline. A {@code null} content clears the panel (empty structured place).
	 *
	 * @param content the raw DG17 EF content, or {@code null}
	 */
	public void load(byte[] content) {
		isSet = false;
		otherSetPlaces.clear();

		String street = "";
		String city = "";
		String region = "";
		String country = "";
		String zip = "";
		String freeText = "";
		boolean free = false;
		boolean noInfo = false;

		if (content != null) {
			try {
				TlvDataObject obj = TlvDataObjectFactory.createTLVDataObject(content);
				if (obj instanceof ConstructedTlvDataObject wrapper) {
					List<TlvDataObject> top = wrapper.getTlvDataObjectContainer().getTlvObjects();
					ConstructedTlvDataObject place = null;
					if (!top.isEmpty() && top.get(0) instanceof ConstructedTlvDataObject first) {
						if (TlvConstants.TAG_SET.equals(first.getTlvTag())) {
							isSet = true;
							List<TlvDataObject> places = first.getTlvDataObjectContainer().getTlvObjects();
							if (!places.isEmpty() && places.get(0) instanceof ConstructedTlvDataObject bound) {
								place = bound;
								for (int i = 1; i < places.size(); i++) {
									otherSetPlaces.add(places.get(i));
								}
							}
						} else {
							place = first;
						}
					}
					if (place != null) {
						TlvTag tag = place.getTlvTag();
						if (TlvConstants.TAG_A2.equals(tag)) {
							noInfo = true;
						} else if (TlvConstants.TAG_A1.equals(tag)) {
							free = true;
							freeText = firstPrimitiveString(place, StandardCharsets.UTF_8);
						} else {
							street = valueOf(place, TlvConstants.TAG_AA, StandardCharsets.UTF_8);
							city = valueOf(place, TlvConstants.TAG_AB, StandardCharsets.UTF_8);
							region = valueOf(place, TlvConstants.TAG_AC, StandardCharsets.UTF_8);
							country = valueOf(place, TlvConstants.TAG_AD, StandardCharsets.US_ASCII);
							zip = valueOf(place, TlvConstants.TAG_AE, StandardCharsets.US_ASCII);
							if (street.isEmpty() && city.isEmpty() && region.isEmpty() && country.isEmpty()
									&& zip.isEmpty()) {
								// None of the structured tags was present, so the individual fields cannot
								// show this address: offer it as free text so that it is not hidden.
								free = true;
								freeText = readableContent(place);
							}
						}
					} else {
						// A wrapper without a place TLV: show whatever it carries as free text.
						free = true;
						freeText = readableContent(wrapper);
					}
				} else {
					// A primitive DG17: its value is the whole address.
					free = true;
					freeText = readableBytes(obj == null ? content : obj.getValueField());
				}
			} catch (RuntimeException e) {
				// Unparseable DG17: keep the data visible as free text so that nothing is dropped.
				free = true;
				freeText = readableBytes(content);
			}
		}

		updating = true;
		try {
			streetField.setText(street);
			cityField.setText(city);
			regionField.setText(region);
			countryField.setText(country);
			zipField.setText(zip);
			freeTextField.setText(freeText);
			freeTextCheck.setSelection(free);
			noInfoCheck.setSelection(noInfo);
		} finally {
			updating = false;
		}
		copyInto(structuredMemento, readStructured());
		// Remember the just-loaded state (normalised via getContent) as the change baseline.
		baselineContent = getContent();
		updateHeader();
		updateEnablement();
	}

	/** Clears the panel (equivalent to loading no DG17). */
	public void clear() {
		load(null);
	}

	/**
	 * Toggles edit mode: enables/disables the checkboxes and fields (respecting the
	 * selected variant) and applies the read-only styling.
	 *
	 * @param editable whether the inputs are editable
	 */
	public void setEditable(boolean editable) {
		this.editable = editable;
		updateEnablement();
	}

	/**
	 * @return {@code true} if the current place content differs from the state loaded last (the
	 *         start state remembered in {@link #load(byte[])}). Toggling a checkbox and returning to
	 *         the original variant therefore reports {@code false}.
	 */
	public boolean isDirty() {
		return baselineContent != null && !Arrays.equals(getContent(), baselineContent);
	}

	/** Restores the fields to the last loaded value and discards unsaved edits. */
	public void revert() {
		load(baselineContent);
	}

	/** Adopts the current field values as the new change baseline. */
	public void rebaseline() {
		baselineContent = getContent();
		updateHeader();
	}

	/**
	 * Builds the DG17 elementary-file content from the current field values.
	 *
	 * @return the raw DG17 EF content (the {@code 0x71} wrapper), never {@code null}
	 */
	public byte[] getContent() {
		ConstructedTlvDataObject place = buildPlace();
		ConstructedTlvDataObject wrapper = new ConstructedTlvDataObject(TAG_DG17);
		if (isSet) {
			ConstructedTlvDataObject set = new ConstructedTlvDataObject(TlvConstants.TAG_SET);
			set.addTlvDataObject(place);
			for (TlvDataObject other : otherSetPlaces) {
				set.addTlvDataObject(other);
			}
			wrapper.addTlvDataObject(set);
		} else {
			wrapper.addTlvDataObject(place);
		}
		return wrapper.toByteArray();
	}

	/** Builds the {@code GeneralPlace} TLV for the currently selected variant. */
	private ConstructedTlvDataObject buildPlace() {
		if (noInfoCheck.getSelection()) {
			return wrapPrimitive(TlvConstants.TAG_A2, NO_PLACE_INFO_MARKER, StandardCharsets.UTF_8);
		}
		if (freeTextCheck.getSelection()) {
			return wrapPrimitive(TlvConstants.TAG_A1, freeTextField.getText(), StandardCharsets.UTF_8);
		}
		ConstructedTlvDataObject sequence = new ConstructedTlvDataObject(TlvConstants.TAG_SEQUENCE);
		addField(sequence, TlvConstants.TAG_AA, TlvConstants.TAG_UTF8_STRING, StandardCharsets.UTF_8, streetField.getText());
		addField(sequence, TlvConstants.TAG_AB, TlvConstants.TAG_UTF8_STRING, StandardCharsets.UTF_8, cityField.getText());
		addField(sequence, TlvConstants.TAG_AC, TlvConstants.TAG_UTF8_STRING, StandardCharsets.UTF_8, regionField.getText());
		addField(sequence, TlvConstants.TAG_AD, TlvConstants.TAG_PRINTABLE_STRING, StandardCharsets.US_ASCII, countryField.getText());
		addField(sequence, TlvConstants.TAG_AE, TlvConstants.TAG_PRINTABLE_STRING, StandardCharsets.US_ASCII, zipField.getText());
		return sequence;
	}

	/** Appends {@code tag -> (typeTag primitive)} to the sequence when the text is non-empty. */
	private void addField(ConstructedTlvDataObject sequence, TlvTag tag, TlvTag typeTag, Charset charset, String text) {
		if (text == null) {
			return;
		}
		String trimmed = text.trim();
		if (trimmed.isEmpty()) {
			return;
		}
		ConstructedTlvDataObject wrapper = new ConstructedTlvDataObject(tag);
		PrimitiveTlvDataObject primitive = new PrimitiveTlvDataObject(typeTag);
		primitive.setValue(trimmed.getBytes(charset));
		wrapper.addTlvDataObject(primitive);
		sequence.addTlvDataObject(wrapper);
	}

	/** Builds a constructed {@code tag} wrapping a single UTF8String primitive with the given text. */
	private ConstructedTlvDataObject wrapPrimitive(TlvTag tag, String text, Charset charset) {
		ConstructedTlvDataObject wrapper = new ConstructedTlvDataObject(tag);
		PrimitiveTlvDataObject primitive = new PrimitiveTlvDataObject(TlvConstants.TAG_UTF8_STRING);
		primitive.setValue((text == null ? "" : text).getBytes(charset));
		wrapper.addTlvDataObject(primitive);
		return wrapper;
	}

	/** Reads the string carried by {@code sequence -> tag -> primitive}, or {@code ""} if absent. */
	private String valueOf(ConstructedTlvDataObject sequence, TlvTag tag, Charset charset) {
		if (!sequence.containsTlvDataObject(tag)) {
			return "";
		}
		TlvDataObject field = sequence.getTlvDataObject(tag);
		if (field instanceof ConstructedTlvDataObject constructed) {
			return firstPrimitiveString(constructed, charset);
		}
		return "";
	}

	/**
	 * Renders a place TLV whose tags the structured fields do not know: the strings of all primitive
	 * parts (nested ones included), joined like the free-text concatenation, else the encoded bytes.
	 *
	 * @param place the place TLV to render
	 * @return a readable representation, never {@code null}
	 */
	private static String readableContent(ConstructedTlvDataObject place) {
		List<String> parts = new ArrayList<>();
		collectPrimitiveStrings(place, parts);
		if (parts.isEmpty()) {
			return readableBytes(place.getValueField());
		}
		return String.join(FREE_TEXT_SEPARATOR, parts);
	}

	/** Collects the non-empty strings of every primitive part below the given TLV, in document order. */
	private static void collectPrimitiveStrings(ConstructedTlvDataObject constructed, List<String> parts) {
		for (TlvDataObject child : constructed.getTlvDataObjectContainer().getTlvObjects()) {
			if (child instanceof ConstructedTlvDataObject nested) {
				collectPrimitiveStrings(nested, parts);
			} else {
				String value = readableBytes(child.getValueField()).trim();
				if (!value.isEmpty()) {
					parts.add(value);
				}
			}
		}
	}

	/**
	 * @param bytes the bytes to render
	 * @return the bytes as text if they are printable, otherwise their hex encoding (so nothing is
	 *         silently lost), and {@code ""} for no bytes
	 */
	private static String readableBytes(byte[] bytes) {
		if (bytes == null || bytes.length == 0) {
			return "";
		}
		String text = new String(bytes, StandardCharsets.UTF_8);
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (Character.isISOControl(c) || c == '\uFFFD') {
				return HexString.encode(bytes);
			}
		}
		return text.trim();
	}

	/** Reads the string carried by the first primitive child of the given constructed TLV. */
	private String firstPrimitiveString(ConstructedTlvDataObject constructed, Charset charset) {
		List<TlvDataObject> children = constructed.getTlvDataObjectContainer().getTlvObjects();
		if (children.isEmpty()) {
			return "";
		}
		return new String(children.get(0).getValueField(), charset);
	}

	/**
	 * Handles the "Free Text Place" checkbox. When it becomes checked, the current structured
	 * values are remembered and concatenated (separated by {@value #FREE_TEXT_SEPARATOR}) into the
	 * free-text field. When it becomes unchecked, the free text is split back into the individual
	 * fields (see {@link #applyFreeTextUncheck()}).
	 */
	private void onFreeTextToggled() {
		updating = true;
		try {
			if (freeTextCheck.getSelection()) {
				boolean fromNoInfo = noInfoCheck.getSelection();
				noInfoCheck.setSelection(false);
				// When coming straight from "no place info" the fields are empty, so fall back to
				// the remembered values. Otherwise remember the current fields before concatenating.
				String[] source;
				if (fromNoInfo) {
					source = structuredMemento.clone();
				} else {
					source = readStructured();
					copyInto(structuredMemento, source);
				}
				writeStructured(source);
				freeTextField.setText(joinFields(source));
			} else {
				applyFreeTextUncheck();
			}
		} finally {
			updating = false;
		}
		onUserEdit();
		updateEnablement();
		requestLayout();
	}

	/**
	 * Splits the free-text field back into the five structured fields. Requires exactly
	 * {@value #EXPECTED_COMMAS} commas. A blank free text simply clears the fields. Otherwise a
	 * warning dialog lets the user keep the free text as it is ("Use old values", which returns the
	 * panel to free-text mode) or discard everything.
	 */
	private void applyFreeTextUncheck() {
		String text = freeTextField.getText();
		if (text == null || text.trim().isEmpty()) {
			clearStructured();
			return;
		}
		long commas = text.chars().filter(c -> c == ',').count();
		if (commas == EXPECTED_COMMAS) {
			String[] parts = text.split(",", -1);
			String[] values = new String[5];
			for (int i = 0; i < values.length; i++) {
				values[i] = parts[i].trim();
			}
			writeStructured(values);
		} else if (openMappingWarning() == DISCARD_VALUES) {
			clearStructured();
		} else {
			// "Use old values": keep the free text itself. The individual fields cannot show it (the reason
			// for this dialog), so the panel goes back to free-text mode with the old content unchanged and
			// does not substitute a remembered structured tuple.
			freeTextCheck.setSelection(true);
		}
	}

	/**
	 * Handles the "NO PLACE INFO" checkbox. When it becomes checked, the current structured values
	 * are remembered and all fields are cleared. When it becomes unchecked, the remembered values
	 * are restored.
	 */
	private void onNoInfoToggled() {
		updating = true;
		try {
			if (noInfoCheck.getSelection()) {
				boolean fromFreeText = freeTextCheck.getSelection();
				freeTextCheck.setSelection(false);
				// Remember the values to restore later: from the structured fields, or, when coming
				// from a still-parseable free text, from that free text.
				if (fromFreeText) {
					rememberFromFreeText();
				} else {
					copyInto(structuredMemento, readStructured());
				}
				clearStructured();
				freeTextField.setText("");
			} else {
				writeStructured(structuredMemento.clone());
			}
		} finally {
			updating = false;
		}
		onUserEdit();
		updateEnablement();
		requestLayout();
	}

	/** Updates the memento from the free-text field if it still splits into exactly the five fields. */
	private void rememberFromFreeText() {
		String text = freeTextField.getText();
		if (text != null && text.chars().filter(c -> c == ',').count() == EXPECTED_COMMAS) {
			String[] parts = text.split(",", -1);
			String[] values = new String[5];
			for (int i = 0; i < values.length; i++) {
				values[i] = parts[i].trim();
			}
			copyInto(structuredMemento, values);
		}
	}

	/**
	 * Warns that the free text cannot be mapped onto the five fields and offers to keep the free text
	 * unchanged or to discard everything.
	 *
	 * @return {@link #USE_OLD_VALUES} or {@link #DISCARD_VALUES}
	 */
	private int openMappingWarning() {
		MessageDialog dialog = new MessageDialog(getShell(), "Mapping not possible", null,
				"The free text cannot be mapped onto the individual address fields because it does not "
						+ "contain exactly " + EXPECTED_COMMAS + " commas.\n\n"
						+ "Keep the free text as it is, or discard all values and clear the fields?",
				MessageDialog.WARNING, new String[] { "Discard values", "Use old values" }, USE_OLD_VALUES) {
			@Override
			protected Button createButton(Composite parent, int id, String label, boolean defaultButton) {
				Button button = super.createButton(parent, id, label, defaultButton);
				// The e4 CSS theme may apply a larger font only after the button is created, leaving
				// the JFace-computed width too small so the label is clipped. Re-fit once styled.
				button.getDisplay().asyncExec(() -> fitButtonWidth(button));
				return button;
			}
		};
		return dialog.open();
	}

	/**
	 * Grows the given button (and its dialog shell) to the button's preferred width so its label is
	 * shown in full, even after a CSS theme enlarged the font past the initially computed width.
	 */
	private static void fitButtonWidth(Button button) {
		if (button == null || button.isDisposed() || !(button.getLayoutData() instanceof GridData gd)) {
			return;
		}
		int preferred = button.computeSize(SWT.DEFAULT, SWT.DEFAULT, true).x;
		if (preferred <= gd.widthHint) {
			return;
		}
		gd.widthHint = preferred;
		Shell shell = button.getShell();
		if (shell == null || shell.isDisposed()) {
			button.requestLayout();
			return;
		}
		// Only ever grow the shell so the wider buttons fit. Never shrink or move it.
		Point current = shell.getSize();
		Point wanted = shell.computeSize(SWT.DEFAULT, SWT.DEFAULT, true);
		shell.setSize(Math.max(current.x, wanted.x), Math.max(current.y, wanted.y));
		shell.layout(true, true);
	}

	/** @return the five structured field values (street, city, region, country, zip). */
	private String[] readStructured() {
		return new String[] { streetField.getText(), cityField.getText(), regionField.getText(),
				countryField.getText(), zipField.getText() };
	}

	/** Writes the five structured field values (street, city, region, country, zip). */
	private void writeStructured(String[] values) {
		streetField.setText(values[0]);
		cityField.setText(values[1]);
		regionField.setText(values[2]);
		countryField.setText(values[3]);
		zipField.setText(values[4]);
	}

	/** Clears the five structured fields. */
	private void clearStructured() {
		writeStructured(new String[] { "", "", "", "", "" });
	}

	/** Copies the five source values into the given destination array. */
	private static void copyInto(String[] destination, String[] source) {
		System.arraycopy(source, 0, destination, 0, 5);
	}

	/** Joins the five field values with {@value #FREE_TEXT_SEPARATOR}, or {@code ""} if all are empty. */
	private String joinFields(String[] values) {
		boolean allEmpty = true;
		for (String value : values) {
			if (value != null && !value.isEmpty()) {
				allEmpty = false;
				break;
			}
		}
		return allEmpty ? "" : String.join(FREE_TEXT_SEPARATOR, values);
	}

	/**
	 * Reacts to any state change (a field edit or a variant checkbox toggle): re-validates,
	 * re-layouts and notifies the change listener. It keeps no sticky modified flag. The dirty
	 * state is derived from {@link #isDirty()} (current content vs. the loaded start state), so a
	 * toggle counts as a change only if it actually changes the content relative to the start.
	 */
	private void onUserEdit() {
		if (updating) {
			return;
		}
		updateHeader();
		revalidateFields();
		requestLayout();
		if (changeListener != null) {
			changeListener.run();
		}
	}

	/** Enables/disables the inputs for the selected variant and applies read-only styling. */
	private void updateEnablement() {
		boolean noInfo = noInfoCheck.getSelection();
		boolean free = freeTextCheck.getSelection();

		freeTextCheck.setEnabled(editable && !noInfo);
		noInfoCheck.setEnabled(editable && !free);

		boolean structuredEnabled = editable && !free && !noInfo;
		setEditableStyle(streetField, structuredEnabled);
		setEditableStyle(cityField, structuredEnabled);
		setEditableStyle(regionField, structuredEnabled);
		setEditableStyle(countryField, structuredEnabled);
		setEditableStyle(zipField, structuredEnabled);
		setEditableStyle(freeTextField, editable && free);

		// Checks the fields every time this runs, for a user action as well as a load, so a loaded
		// address is judged like every other data group (see EIDPanel).
		revalidateFields();

		showRow(structuredRow, !free);
		showRow(freeTextRow, free);
		requestLayout();
	}

	/** Drops the validation feedback of every field, without judging the current content. */
	private void clearValidationFeedback() {
		for (ValidatedField validated : validatedFields) {
			Text field = validated.field;
			Label warning = validated.warning;
			if (warning != null && !warning.isDisposed()) {
				warning.setText("");
				warning.setToolTipText(null);
				warning.setVisible(false);
				if (warning.getLayoutData() instanceof GridData gd) {
					gd.exclude = true;
				}
			}
			if (field != null && !field.isDisposed() && field.getEditable()) {
				// Only an editable field carries the plain input background. A read-only one keeps the look
				// setEditableStyle gave it.
				field.setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
			}
		}
	}

	/** Re-runs each field's checker (only for the currently active inputs) and updates its warning + colour. */
	private void revalidateFields() {
		for (ValidatedField validated : validatedFields) {
			applyValidation(validated);
		}
	}

	/**
	 * Applies a field's checker result: a yellow (warning) or red (error) highlight plus the reason
	 * for an active input, or the plain read-only look with no message when the input is disabled
	 * (wrong variant or not in edit mode). Mirrors the validation feedback of {@link RetrievedDataPanel}.
	 */
	private void applyValidation(ValidatedField validated) {
		Text field = validated.field;
		if (field == null || field.isDisposed()) {
			return;
		}
		boolean active = field.getEditable();
		FieldCheckResult result = active ? validated.checker.check(field.getText()) : FieldCheckResult.OK;
		String reason = result.getReason();
		boolean show = active && !reason.isEmpty();
		Label warning = validated.warning;
		if (warning != null && !warning.isDisposed()) {
			warning.setText(show ? reason : "");
			warning.setToolTipText(show ? reason : null);
			warning.setVisible(show);
			if (warning.getLayoutData() instanceof GridData gd) {
				gd.exclude = !show;
			}
		}
		if (!active) {
			return; // keep the read-only background applied by setEditableStyle
		}
		switch (result.getState()) {
		case WARNING:
			field.setBackground(getDisplay().getSystemColor(SWT.COLOR_YELLOW));
			break;
		case ERROR:
			field.setBackground(getDisplay().getSystemColor(SWT.COLOR_RED));
			break;
		case OK:
		default:
			field.setBackground(getDisplay().getSystemColor(SWT.COLOR_LIST_BACKGROUND));
			break;
		}
	}

	private void setEditableStyle(Text field, boolean fieldEditable) {
		if (field == null || field.isDisposed()) {
			return;
		}
		field.setEditable(fieldEditable);
		Color bg = getDisplay()
				.getSystemColor(fieldEditable ? SWT.COLOR_LIST_BACKGROUND : SWT.COLOR_WIDGET_BACKGROUND);
		field.setBackground(bg);
	}

	private void showRow(Composite row, boolean visible) {
		if (row == null || row.isDisposed()) {
			return;
		}
		row.setVisible(visible);
		Object data = row.getLayoutData();
		if (data instanceof GridData gd) {
			gd.exclude = !visible;
		}
	}

	private void updateHeader() {
		if (frame == null || frame.isDisposed()) {
			return;
		}
		String title = headerText.replace("\n", " ");
		frame.setText(isDirty() ? title + " *" : title);
		frame.requestLayout();
	}
}
