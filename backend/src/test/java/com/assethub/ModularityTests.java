package com.assethub;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/** Fails the build when a module breaks the layer rules in docs/Module_Layout.md §3.4. */
class ModularityTests {

	private final ApplicationModules modules = ApplicationModules.of(AssetHubApplication.class);

	@Test
	void verifiesModuleBoundaries() {
		modules.verify();
	}

	@Test
	void writesModuleDocumentation() {
		new Documenter(modules).writeDocumentation();
	}

}
