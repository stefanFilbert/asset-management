package com.assethub.support;

import com.assethub.AssetHubApplication;
import org.springframework.boot.SpringApplication;

/** Run the API locally against a throwaway PostgreSQL container (no Compose needed). */
public class LocalDevApplication {

	public static void main(String[] args) {
		SpringApplication.from(AssetHubApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
