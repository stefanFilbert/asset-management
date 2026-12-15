package com.assethub.shared;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** Helpers for the small parent/child trees of master data (categories, locations). */
public final class Trees {

	private Trees() {
	}

	/** The id and all ids below it. Assumes the tree has no cycles, which the owning services guarantee. */
	public static <T> Set<Long> withDescendants(long id, List<T> all, Function<T, Long> idOf, Function<T, Long> parentOf) {
		var result = new HashSet<Long>();
		result.add(id);
		for (boolean grew = true; grew;) {
			grew = false;
			for (var node : all) {
				if (parentOf.apply(node) != null && result.contains(parentOf.apply(node)) && result.add(idOf.apply(node))) {
					grew = true;
				}
			}
		}
		return result;
	}

}
