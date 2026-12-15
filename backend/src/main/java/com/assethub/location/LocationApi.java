package com.assethub.location;

import java.util.Set;

import com.assethub.location.internal.LocationService;
import org.springframework.stereotype.Component;

/** Entry point for other modules. */
@Component
public class LocationApi {

	private final LocationService service;

	LocationApi(LocationService service) {
		this.service = service;
	}

	public boolean isActive(long locationId) {
		return service.find(locationId).map(LocationView::active).orElse(false);
	}

	/** The location and everything inside it, so filtering on a site includes its floors and rooms. */
	public Set<Long> withDescendants(long locationId) {
		return service.withDescendants(locationId);
	}

}
