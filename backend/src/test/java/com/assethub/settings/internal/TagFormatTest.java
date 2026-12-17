package com.assethub.settings.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class TagFormatTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 17);

	@Test
	void rendersPrefixYearAndPaddedNumber() {
		assertThat(TagFormat.parse("{PREFIX}-{NNNNN}").render("AST-LPT", 42, DAY)).isEqualTo("AST-LPT-00042");
		assertThat(TagFormat.parse("{PREFIX}.{YYYY}.{NNNN}").render("FUR", 7, DAY)).isEqualTo("FUR.2026.0007");
		assertThat(TagFormat.parse("ID_{PREFIX}-{YY}{NNN}").render("CAR", 1234, DAY)).isEqualTo("ID_CAR-261234");
	}

	@Test
	void refusesFormatsThatCanCollideOrBreakQrUrls() {
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{NNNNN}")).withMessageContaining("{PREFIX}");
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{PREFIX}-{PREFIX}-{NNNN}"));
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{PREFIX}-{NN}")).withMessageContaining("3 to 8");
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{PREFIX}{NNNNN}")).withMessageContaining("next to {PREFIX}");
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{PREFIX}/{NNNNN}")).withMessageContaining("position 9");
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{prefix}-{NNNNN}"));
		assertThatIllegalArgumentException().isThrownBy(() -> TagFormat.parse("{PREFIX}-{YYYY}-{YYYY}-{NNNNNNNN}"))
			.withMessageContaining("32");
	}

}
