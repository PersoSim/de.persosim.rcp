package de.persosim.rcp.dialogs;

import java.io.File;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.globaltester.logging.BasicLogger;
import org.globaltester.logging.tags.LogLevel;

import de.persosim.simulator.preferences.PersoSimPreferenceManager;

/**
 * File chooser built from SWT widgets instead of the platform's {@link org.eclipse.swt.widgets.FileDialog},
 * whose buttons and labels come from the operating system's display language. Everything here is
 * English and follows the wizard's look.
 * <p>
 * The API mirrors {@code FileDialog} ({@link #setText(String)},
 * {@link #setFilterExtensions(String[])}, {@link #setFilterNames(String[])},
 * {@link #setFilterPath(String)}, {@link #setFileName(String)}, {@link #setOverwrite(boolean)} and
 * {@link #openDlg()} returning the absolute path or {@code null}), so a call site can be switched by
 * exchanging the constructor.
 * <p>
 * The directory of the last chosen file is remembered across dialogs and restarts (preference
 * {@value #CFG_LAST_PATH}), so the next dialog opens where the user left off unless the caller
 * requests a specific {@link #setFilterPath(String) filter path}. A call site can additionally keep
 * its own memory with {@link #setPathMemory(String)} (e.g. {@link #MEMORY_TRUST_POINTS}). As long as
 * that one is empty, the shared last path is used.
 */
public class PersoSimFileDialog extends Dialog {

	/** Label of the parent-directory entry shown as the first row. */
	private static final String PARENT_ENTRY = "..";
	/** Filter pattern accepting everything, also used when no filter was set. */
	private static final String ALL_FILES = "*.*";

	/** Preference holding the directory of the file chosen last, shared by all file dialogs. */
	private static final String CFG_LAST_PATH = "FILE_DIALOG_LAST_PATH";

	/** Own path memory of the profile dialogs (select / save a {@code .perso}). */
	public static final String MEMORY_PROFILES = "PROFILES";
	/** Own path memory of the trust point dialogs (import / save a {@code .cvcert}). */
	public static final String MEMORY_TRUST_POINTS = "TRUSTPOINTS";
	/** Own path memory of the "Export to JSON" dialog. */
	public static final String MEMORY_JSON_EXPORT = "JSONEXPORT";
	/** Own path memory of the DS certificate / DS key dialogs of the signature settings. */
	public static final String MEMORY_DS_FILES = "DSFILES";
	/** Own path memory of the Municipality ID (DG18) binary load / save dialogs. */
	public static final String MEMORY_MUNICIPALITY_ID = "MUNICIPALITYID";

	private static final DateTimeFormatter MODIFIED_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	private static final DecimalFormat SIZE_FORMAT = new DecimalFormat("#,##0");

	/** {@link SWT#OPEN} or {@link SWT#SAVE}, deciding the button label and the overwrite check. */
	private final int style;

	private String title;
	private String[] filterExtensions = { ALL_FILES };
	/** File names the table leaves out, see {@link #setHiddenFileNames(List)}. */
	private List<String> hiddenFileNames = List.of();
	private String[] filterNames = {};
	private String filterPath;
	private String fileName = "";
	/** Name of this call site's own path memory, or {@code null} to only use the shared one. */
	private String pathMemory;
	private boolean overwrite;

	/** The directory currently listed. */
	private File directory;
	/** Index of the active entry in {@link #filterExtensions}. */
	private int filterIndex;
	/** The result of {@link #openDlg()}: absolute path, or {@code null} when cancelled. */
	private String selectedPath;
	/** Guards the location field while it is rewritten programmatically. */
	private boolean updatingLocation;

	private Text locationText;
	private Table table;
	private Text fileNameText;
	private Combo filterCombo;

	/**
	 * @param parentShell the shell to centre on
	 * @param style       {@link SWT#OPEN} to pick an existing file, {@link SWT#SAVE} to name one
	 */
	public PersoSimFileDialog(Shell parentShell, int style) {
		super(parentShell);
		this.style = style;
		setShellStyle(getShellStyle() | SWT.RESIZE);
	}

	/** @param title the dialog title, as in {@code FileDialog.setText} */
	public void setText(String title) {
		this.title = title;
	}

	/** @param filterExtensions the patterns to filter by, e.g. <code>{"*.perso", "*.*"}</code> */
	public void setFilterExtensions(String[] filterExtensions) {
		if (filterExtensions != null && filterExtensions.length > 0) {
			this.filterExtensions = filterExtensions.clone();
		}
	}

	/** @param filterNames the names shown for the patterns (the pattern itself is shown if absent) */
	public void setFilterNames(String[] filterNames) {
		this.filterNames = filterNames == null ? new String[0] : filterNames.clone();
	}

	/** @param filterPath the directory to start in */
	public void setFilterPath(String filterPath) {
		this.filterPath = filterPath;
	}

	/** @param fileName the file name to preset */
	public void setFileName(String fileName) {
		this.fileName = fileName == null ? "" : fileName;
	}

	/**
	 * Gives this call site its own path memory, remembered separately from the shared last path.
	 *
	 * @param pathMemory one of the {@code MEMORY_*} names, or {@code null} for the shared memory only
	 */
	public void setPathMemory(String pathMemory) {
		this.pathMemory = pathMemory;
	}

	/** @param overwrite whether to ask before overwriting an existing file (SAVE only) */
	public void setOverwrite(boolean overwrite) {
		this.overwrite = overwrite;
	}

	/** @return the directory of the chosen file, or {@code null} if the dialog was cancelled */
	public String getFilterPath() {
		return directory == null ? filterPath : directory.getAbsolutePath();
	}

	/** @return the name of the chosen file without its directory */
	public String getFileName() {
		return fileName;
	}

	/**
	 * Opens the dialog modally.
	 *
	 * @return the absolute path of the chosen file, or {@code null} if the dialog was cancelled
	 */
	public String openDlg() {
		selectedPath = null;
		super.open();
		return selectedPath;
	}

	@Override
	protected void configureShell(Shell newShell) {
		super.configureShell(newShell);
		newShell.setText(title == null ? "Select a file" : title);
		// The pages' font, like the other PersoSim dialogs.
		newShell.setFont(getParentShell().getFont());
	}

	@Override
	protected Point getInitialSize() {
		return new Point(700, 500);
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite area = (Composite) super.createDialogArea(parent);
		GridLayout areaLayout = new GridLayout(3, false);
		areaLayout.marginWidth = 10;
		areaLayout.marginHeight = 10;
		area.setLayout(areaLayout);

		Label locationLabel = new Label(area, SWT.NONE);
		locationLabel.setText("Location:");

		locationText = new Text(area, SWT.BORDER);
		locationText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		locationText.setToolTipText("Directory being listed. Type or paste a path to go there.");
		// Follow the typing as soon as it denotes an existing directory, without rewriting the entry;
		// Enter additionally normalises the field to the directory's absolute path.
		locationText.addListener(SWT.Modify, e -> onLocationTyped());
		locationText.addListener(SWT.DefaultSelection, e -> listDirectory(new File(locationText.getText().trim())));

		Button up = new Button(area, SWT.PUSH);
		up.setText("Up");
		up.setToolTipText("Go to the parent directory");
		up.addListener(SWT.Selection, e -> goUp());

		table = new Table(area, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
		GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
		tableData.horizontalSpan = 3;
		table.setLayoutData(tableData);
		table.setHeaderVisible(true);
		table.setLinesVisible(false);
		createColumn("Name", 340);
		createColumn("Size", 110);
		createColumn("Modified", 150);
		table.addListener(SWT.Selection, e -> onRowSelected());
		table.addListener(SWT.DefaultSelection, e -> onRowActivated());

		Label nameLabel = new Label(area, SWT.NONE);
		nameLabel.setText("File name:");

		fileNameText = new Text(area, SWT.BORDER);
		GridData nameData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		nameData.horizontalSpan = 2;
		fileNameText.setLayoutData(nameData);
		fileNameText.setText(fileName);

		Label typeLabel = new Label(area, SWT.NONE);
		typeLabel.setText("File type:");

		filterCombo = new Combo(area, SWT.READ_ONLY);
		GridData filterData = new GridData(SWT.FILL, SWT.CENTER, true, false);
		filterData.horizontalSpan = 2;
		filterCombo.setLayoutData(filterData);
		for (int i = 0; i < filterExtensions.length; i++) {
			filterCombo.add(i < filterNames.length ? filterNames[i] : filterExtensions[i]);
		}
		filterCombo.select(0);
		filterCombo.addListener(SWT.Selection, e -> {
			filterIndex = filterCombo.getSelectionIndex();
			listDirectory(directory);
		});

		listDirectory(startDirectory());
		return area;
	}

	@Override
	protected void createButtonsForButtonBar(Composite parent) {
		createButton(parent, IDialogConstants.OK_ID, (style & SWT.SAVE) != 0 ? "Save" : "Open", true);
		createButton(parent, IDialogConstants.CANCEL_ID, "Cancel", false);
	}

	@Override
	protected void okPressed() {
		String name = fileNameText.getText().trim();
		if (name.isEmpty()) {
			MessageDialog.openInformation(getShell(), "No file selected", "Please enter or select a file name.");
			return;
		}

		File chosen = new File(name);
		if (!chosen.isAbsolute()) {
			chosen = new File(directory, name);
		}
		if (chosen.isDirectory()) {
			// A directory in the name field means "go there", not "choose it".
			listDirectory(chosen);
			return;
		}

		if ((style & SWT.SAVE) != 0) {
			if (overwrite && chosen.exists()
					&& !MessageDialog.openQuestion(getShell(), "File already exists",
							"'" + chosen.getName() + "' already exists.\n\nDo you want to replace it?")) {
				return;
			}
		} else if (!chosen.isFile()) {
			MessageDialog.openInformation(getShell(), "File not found",
					"'" + chosen.getAbsolutePath() + "' does not exist.");
			return;
		}

		selectedPath = chosen.getAbsolutePath();
		fileName = chosen.getName();
		directory = chosen.getParentFile();
		if (directory != null) {
			// Remember where the user ended up, so the next dialog starts there: in this call site's
			// own memory if it has one, and always in the shared one used as fallback.
			String path = directory.getAbsolutePath();
			if (pathMemory != null) {
				PersoSimPreferenceManager.storePreference(memoryKey(pathMemory), path);
			}
			PersoSimPreferenceManager.storePreference(CFG_LAST_PATH, path);
		}
		super.okPressed();
	}

	/** Replaces the location field's content without triggering the navigation listener. */
	private void setLocationText(String path) {
		if (locationText.getText().equals(path)) {
			return;
		}
		updatingLocation = true;
		try {
			int caret = locationText.getCaretPosition();
			locationText.setText(path);
			locationText.setSelection(Math.min(caret, path.length()));
		} finally {
			updatingLocation = false;
		}
	}

	private void createColumn(String header, int width) {
		TableColumn column = new TableColumn(table, SWT.NONE);
		column.setText(header);
		column.setWidth(width);
	}

	/**
	 * @return the directory to list first: the caller's filter path, else this call site's own
	 *         remembered directory, else the shared one from the last chosen file, else the user's
	 *         home, each reduced to its first existing parent directory
	 */
	private File startDirectory() {
		File requested = existingDirectory(filterPath);
		if (requested != null) {
			return requested;
		}
		if (pathMemory != null) {
			File own = existingDirectory(PersoSimPreferenceManager.getPreference(memoryKey(pathMemory)));
			if (own != null) {
				return own;
			}
		}
		File shared = existingDirectory(PersoSimPreferenceManager.getPreference(CFG_LAST_PATH));
		if (shared != null) {
			return shared;
		}
		return new File(System.getProperty("user.home", "."));
	}

	/**
	 * @param memory one of the {@code MEMORY_*} names
	 * @return the preference key holding that memory's directory
	 */
	private static String memoryKey(String memory) {
		return CFG_LAST_PATH + "_" + memory;
	}

	/**
	 * @param path a path that may be missing, a file, or {@code null}
	 * @return the path's first existing directory (itself or a parent), or {@code null} if there is
	 *         none or the path was blank
	 */
	private static File existingDirectory(String path) {
		if (path == null || path.isBlank()) {
			return null;
		}
		File candidate = new File(path);
		while (candidate != null && !candidate.isDirectory()) {
			candidate = candidate.getParentFile();
		}
		return candidate;
	}

	/**
	 * Navigates to the directory the user is typing, as soon as the entry denotes an existing one. The
	 * text itself is left untouched so typing is not disturbed.
	 */
	private void onLocationTyped() {
		if (updatingLocation) {
			return;
		}
		File typed = new File(locationText.getText().trim());
		if (typed.isDirectory() && !typed.equals(directory)) {
			listDirectory(typed, false);
		}
	}

	/** Lists the given directory and shows its path in the location field. */
	private void listDirectory(File target) {
		listDirectory(target, true);
	}

	/**
	 * Lists the given directory, ignoring a path that cannot be read.
	 *
	 * @param target       the directory to list
	 * @param syncLocation whether to replace the location field with the directory's absolute path
	 */
	private void listDirectory(File target, boolean syncLocation) {
		if (target == null || !target.isDirectory()) {
			return;
		}
		directory = target;
		if (syncLocation) {
			setLocationText(directory.getAbsolutePath());
		}
		table.removeAll();

		if (directory.getParentFile() != null) {
			TableItem parentItem = new TableItem(table, SWT.NONE);
			parentItem.setText(0, PARENT_ENTRY);
			parentItem.setData(directory.getParentFile());
		}

		File[] children = directory.listFiles();
		if (children == null) {
			BasicLogger.log("File dialog cannot read '" + directory.getAbsolutePath() + "'", LogLevel.WARN);
			return;
		}

		List<File> directories = new ArrayList<>();
		List<File> files = new ArrayList<>();
		for (File child : children) {
			if (child.isHidden()) {
				continue;
			}
			if (child.isDirectory()) {
				directories.add(child);
			} else if (!hiddenFileNames.contains(child.getName()) && matchesFilter(child.getName())) {
				files.add(child);
			}
		}
		Comparator<File> byName = Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER);
		directories.sort(byName);
		files.sort(byName);

		for (File dir : directories) {
			addRow(dir, "", true);
		}
		for (File file : files) {
			addRow(file, SIZE_FORMAT.format(file.length()) + " B", false);
		}
	}

	private void addRow(File file, String size, boolean isDirectory) {
		TableItem item = new TableItem(table, SWT.NONE);
		item.setText(0, isDirectory ? "[" + file.getName() + "]" : file.getName());
		item.setText(1, size);
		item.setText(2, MODIFIED_FORMAT
				.format(Instant.ofEpochMilli(file.lastModified()).atZone(ZoneId.systemDefault())));
		item.setData(file);
	}

	/**
	 * Hides individual files from the table, whatever the filter says. Used for a file the application knows
	 * about but must not offer (the reference profile {@code DefaultPersoGt.perso}, for instance).
	 *
	 * @param fileNames the file names to leave out, {@code null} for none
	 */
	public void setHiddenFileNames(List<String> fileNames) {
		this.hiddenFileNames = fileNames == null ? List.of() : List.copyOf(fileNames);
	}

	/** @return whether the name matches the active filter pattern (only {@code *.ext} and {@code *.*}) */
	private boolean matchesFilter(String name) {
		String pattern = filterExtensions[Math.min(filterIndex, filterExtensions.length - 1)];
		if (pattern == null || pattern.isBlank() || ALL_FILES.equals(pattern) || "*".equals(pattern)) {
			return true;
		}
		return Arrays.stream(pattern.split(";"))
				.map(String::trim)
				.anyMatch(single -> ALL_FILES.equals(single) || (single.startsWith("*.")
						&& name.toLowerCase().endsWith(single.substring(1).toLowerCase())));
	}

	private void goUp() {
		if (directory != null && directory.getParentFile() != null) {
			listDirectory(directory.getParentFile());
		}
	}

	/** Puts the selected file's name into the name field. A directory only stays selected. */
	private void onRowSelected() {
		File selected = selectedFile();
		if (selected != null && selected.isFile()) {
			fileNameText.setText(selected.getName());
		}
	}

	/** Double click / Enter: enter a directory, or accept a file. */
	private void onRowActivated() {
		File selected = selectedFile();
		if (selected == null) {
			return;
		}
		if (selected.isDirectory()) {
			listDirectory(selected);
		} else {
			fileNameText.setText(selected.getName());
			okPressed();
		}
	}

	private File selectedFile() {
		TableItem[] selection = table.getSelection();
		return selection.length == 0 || !(selection[0].getData() instanceof File file) ? null : file;
	}
}
