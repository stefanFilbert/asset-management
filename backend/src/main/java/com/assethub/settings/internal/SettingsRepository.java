package com.assethub.settings.internal;

import static com.assethub.shared.jooq.Tables.SETTING;

import java.time.OffsetDateTime;
import java.util.Optional;

import com.assethub.settings.GeneralSettings;
import com.assethub.settings.Logo;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
class SettingsRepository {

	private final DSLContext dsl;

	SettingsRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	GeneralSettings general() {
		return dsl.select(SETTING.COMPANY_NAME, SETTING.TAG_FORMAT, SETTING.DEFAULT_LANGUAGE, SETTING.LOGO_TYPE.isNotNull(),
				SETTING.UPDATED_AT)
			.from(SETTING)
			.fetchSingle(r -> new GeneralSettings(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
	}

	void update(String companyName, String tagFormat, String language, OffsetDateTime at, String by) {
		dsl.update(SETTING)
			.set(SETTING.COMPANY_NAME, companyName)
			.set(SETTING.TAG_FORMAT, tagFormat)
			.set(SETTING.DEFAULT_LANGUAGE, language)
			.set(SETTING.UPDATED_AT, at)
			.set(SETTING.UPDATED_BY, by)
			.execute();
	}

	Optional<Logo> logo() {
		return dsl.select(SETTING.LOGO, SETTING.LOGO_TYPE)
			.from(SETTING)
			.where(SETTING.LOGO.isNotNull())
			.fetchOptional(r -> new Logo(r.value1(), r.value2()));
	}

	/** Null removes the logo. */
	void setLogo(Logo logo, OffsetDateTime at, String by) {
		dsl.update(SETTING)
			.set(SETTING.LOGO, logo == null ? null : logo.bytes())
			.set(SETTING.LOGO_TYPE, logo == null ? null : logo.type())
			.set(SETTING.UPDATED_AT, at)
			.set(SETTING.UPDATED_BY, by)
			.execute();
	}

}
