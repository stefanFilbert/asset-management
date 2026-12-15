package com.assethub.category.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import org.junit.jupiter.api.Test;

class CustomFieldValidatorTest {

	private final List<CustomField> fields = List.of(
			field("ram", CustomFieldType.DROPDOWN, true, List.of("16 GB", "32 GB")),
			field("cpu", CustomFieldType.TEXT, false, null),
			field("km", CustomFieldType.NUMBER, false, null),
			field("stnk_due", CustomFieldType.DATE, false, null),
			field("encrypted", CustomFieldType.BOOLEAN, true, null),
			field("bios_password", CustomFieldType.ENCRYPTED_TEXT, false, null));

	@Test
	void normalisesValidValues() {
		var result = CustomFieldValidator.validate(fields,
				Map.of("ram", "32 GB", "cpu", "  i7  ", "km", "12500.5", "stnk_due", "2027-03-01", "encrypted", "FALSE"));
		assertThat(result.errors()).isEmpty();
		assertThat(result.values()).containsEntry("cpu", "i7")
			.containsEntry("km", new BigDecimal("12500.5"))
			.containsEntry("encrypted", false)
			.doesNotContainKey("bios_password");
	}

	@Test
	void reportsEveryProblemByKey() {
		var input = new HashMap<String, Object>();
		input.put("ram", "64 GB");
		input.put("km", "lots");
		input.put("stnk_due", "01/03/2027");
		input.put("cpu", 42);
		input.put("color", "red");
		input.put("bios_password", "x".repeat(CustomFieldValidator.MAX_TEXT + 1));
		var errors = CustomFieldValidator.validate(fields, input).errors();
		assertThat(errors).containsExactlyInAnyOrderEntriesOf(Map.of(
				"ram", "NOT_AN_OPTION", "km", "NOT_NUMBER", "stnk_due", "NOT_DATE", "cpu", "NOT_TEXT",
				"color", "UNKNOWN_FIELD", "encrypted", "REQUIRED", "bios_password", "TOO_LONG"));
	}

	@Test
	void blankRequiredValueIsMissing() {
		assertThat(CustomFieldValidator.validate(fields, Map.of("ram", " ", "encrypted", true)).errors())
			.containsExactly(Map.entry("ram", "REQUIRED"));
	}

	private static CustomField field(String key, CustomFieldType type, boolean required, List<String> options) {
		return new CustomField(1, key, key, type, required, options, 0);
	}

}
