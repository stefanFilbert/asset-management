package com.assethub.location.internal;

import static com.assethub.shared.jooq.Tables.LOCATION;

import java.util.List;
import java.util.Optional;

import com.assethub.location.LocationKind;
import com.assethub.location.LocationView;
import com.assethub.shared.jooq.tables.records.LocationRecord;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
class LocationRepository {

	private final DSLContext dsl;

	LocationRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	List<LocationView> findAll(boolean includeInactive) {
		return dsl.selectFrom(LOCATION)
			.where(includeInactive ? LOCATION.ACTIVE.isNotNull() : LOCATION.ACTIVE.isTrue())
			.orderBy(LOCATION.NAME)
			.fetch(LocationRepository::toView);
	}

	Optional<LocationView> find(long id) {
		return dsl.selectFrom(LOCATION).where(LOCATION.ID.eq(id)).fetchOptional(LocationRepository::toView);
	}

	boolean hasActiveChildren(long id) {
		return dsl.fetchExists(LOCATION, LOCATION.PARENT_ID.eq(id).and(LOCATION.ACTIVE.isTrue()));
	}

	long insert(Long parentId, LocationKind kind, String name) {
		return dsl.insertInto(LOCATION)
			.set(LOCATION.PARENT_ID, parentId)
			.set(LOCATION.KIND, kind.name())
			.set(LOCATION.NAME, name)
			.returning(LOCATION.ID)
			.fetchSingle(LOCATION.ID);
	}

	void update(long id, String name, boolean active) {
		dsl.update(LOCATION).set(LOCATION.NAME, name).set(LOCATION.ACTIVE, active).where(LOCATION.ID.eq(id)).execute();
	}

	private static LocationView toView(LocationRecord r) {
		return new LocationView(r.getId(), r.getParentId(), LocationKind.valueOf(r.getKind()), r.getName(), r.getActive());
	}

}
