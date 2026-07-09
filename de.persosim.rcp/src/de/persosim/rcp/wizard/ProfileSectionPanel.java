package de.persosim.rcp.wizard;

import java.util.Collections;
import java.util.List;

import de.persosim.simulator.perso.Personalization;

/**
 * A section displayed inside a {@link RetrievedDataPanel} that participates in its shared Edit/Done
 * flow. The container owns the single header bar with the Edit/Done button and drives editing across
 * all of its sections through this contract.
 * <p>
 * Read-only sections (e.g. {@link CredentialPanel}) only implement {@link #update(Personalization)}
 * and inherit the no-op default edit behaviour. Fully editable sections (e.g. {@link EIDPanel})
 * override the edit methods.
 */
public interface ProfileSectionPanel {

	/**
	 * Loads the section's data from the given personalization.
	 *
	 * @param perso the personalization to display, or {@code null} to clear
	 */
	void update(Personalization perso);

	/** Makes the section's fields editable ({@code true}) or read-only ({@code false}). */
	default void setEditing(boolean editing) {
		// read-only by default
	}

	/** @return {@code true} if the section has unsaved changes. */
	default boolean isDirty() {
		return false;
	}

	/**
	 * Validates the section's fields, marking invalid ones.
	 *
	 * @return {@code true} if every field is valid
	 */
	default boolean validate() {
		return true;
	}

	/** Discards all unsaved edits and restores the loaded values. */
	default void revertChanges() {
		// nothing editable by default
	}

	/** Restores only the fields currently in error, so they are saved with their previous value. */
	default void revertInvalidFields() {
		// nothing editable by default
	}

	/**
	 * Writes the section's edits back into the shared personalization.
	 *
	 * @return the labels of fields that could not be written back (empty if all were applied)
	 */
	default List<String> applyChangesToPerso() {
		return Collections.emptyList();
	}

	/** Adopts the current values as the new change baseline (after a successful save). */
	default void rebaseline() {
		// nothing editable by default
	}
}
