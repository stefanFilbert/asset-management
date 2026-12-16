package com.assethub.selfservice.internal;

import java.util.List;

import com.assethub.access.AccessApi;
import com.assethub.organisation.OrganisationApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the signed-in employee holds (FR-ESS-01). People with no employee record hold nothing. */
@Service
public class SelfServiceService {

	private final MyAssetsRepository repository;

	private final AccessApi access;

	private final OrganisationApi organisation;

	SelfServiceService(MyAssetsRepository repository, AccessApi access, OrganisationApi organisation) {
		this.repository = repository;
		this.access = access;
		this.organisation = organisation;
	}

	@Transactional // not read-only: the employee's first sign-in links their employee record
	public List<MyAssetView> myAssets() {
		return organisation.employeeOf(access.currentUser()).map(e -> repository.held(e.id())).orElse(List.of());
	}

}
