package com.assethub.shared.sql;

import org.jooq.Condition;
import org.jooq.Field;

/** Text search conditions that PostgreSQL's trigram (gin_trgm_ops) indexes can serve. */
public final class Like {

	private Like() {
	}

	/**
	 * {@code field ILIKE '%text%'}, with %, _ and ! in {@code text} taken literally. jOOQ's {@code containsIgnoreCase}
	 * renders {@code lower(field) LIKE …}, which a trigram index on the plain column cannot use.
	 */
	public static Condition containsIgnoreCase(Field<String> field, String text) {
		var escaped = text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
		return field.likeIgnoreCase("%" + escaped + "%", '!');
	}

}
