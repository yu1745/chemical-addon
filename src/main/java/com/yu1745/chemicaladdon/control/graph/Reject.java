package com.yu1745.chemicaladdon.control.graph;

import java.util.Locale;

/** Why an edit was refused; the lang key is {@code control.chemicaladdon.reject.<key>}. */
public enum Reject {
	NO_SUCH_CARD, NO_SUCH_PIN, SELF, TYPE, LOOP, TOO_MANY, BAD_CARD, DUPLICATE;

	public String key() {
		return name().toLowerCase(Locale.ROOT);
	}
}
