package com.assethub.importing.internal;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.assethub.category.CategoryView;
import com.assethub.location.LocationView;
import com.assethub.organisation.DepartmentView;

/**
 * Finds categories, locations and departments by what people type in a spreadsheet: a code (for locations, the
 * path "Site / Floor / Room") or a name, ignoring case and extra spaces. Only active records can be found.
 */
final class Lookups {

	/** The id found, or the error code: UNKNOWN or AMBIGUOUS. */
	record Found(Long id, String error) {
	}

	final Index categories = new Index();

	final Index locations = new Index();

	final Index departments = new Index();

	/** Active locations' paths, sorted, for the template's Lists sheet. */
	final Set<String> locationPaths = new TreeSet<>();

	Lookups(List<CategoryView> categories, List<LocationView> allLocations, List<DepartmentView> departments) {
		categories.stream().filter(CategoryView::active).forEach(c -> this.categories.add(c.id(), c.code(), c.name()));
		departments.forEach(d -> this.departments.add(d.id(), d.code(), d.name()));
		Map<Long, LocationView> byId = allLocations.stream().collect(Collectors.toMap(LocationView::id, l -> l));
		for (var l : allLocations) {
			if (!l.active()) continue;
			var path = l.name();
			for (var p = l.parentId() == null ? null : byId.get(l.parentId()); p != null; p = p.parentId() == null ? null : byId.get(p.parentId())) {
				path = p.name() + " / " + path;
			}
			locationPaths.add(path);
			this.locations.add(l.id(), path(path), l.name());
		}
	}

	Found location(String text) {
		return locations.find(path(text));
	}

	static String normal(String s) {
		return s.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	/** "Head Office › 2F > Room 201" and "head office/2f/room 201" are the same path. */
	static String path(String s) {
		return Arrays.stream(s.split("[/>›]")).map(Lookups::normal).filter(p -> !p.isEmpty()).collect(Collectors.joining("/"));
	}

	static final class Index {

		private final Map<String, Set<Long>> codes = new HashMap<>();

		private final Map<String, Set<Long>> names = new HashMap<>();

		void add(long id, String code, String name) {
			codes.computeIfAbsent(normal(code), k -> new LinkedHashSet<>()).add(id);
			names.computeIfAbsent(normal(name), k -> new LinkedHashSet<>()).add(id);
		}

		/** A code wins over a name; a name shared by several records is ambiguous. */
		Found find(String text) {
			var key = normal(text);
			for (var map : List.of(codes, names)) {
				var ids = map.getOrDefault(key, Set.of());
				if (ids.size() == 1) return new Found(ids.iterator().next(), null);
				if (ids.size() > 1) return new Found(null, "AMBIGUOUS");
			}
			return new Found(null, "UNKNOWN");
		}
	}

}
