package com.assethub.shared.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class EncryptorTest {

	private final Encryptor encryptor = new Encryptor(Base64.getEncoder().encodeToString(new byte[32]));

	@Test
	void roundTripsWithAFreshIvEachTime() {
		var a = encryptor.encrypt("BIOS: hunter2 ✓");
		assertThat(a).startsWith("v1:").isNotEqualTo(encryptor.encrypt("BIOS: hunter2 ✓"));
		assertThat(encryptor.decrypt(a)).isEqualTo("BIOS: hunter2 ✓");
	}

	@Test
	void rejectsTamperingAndOtherKeys() {
		var token = encryptor.encrypt("secret");
		var bytes = Base64.getDecoder().decode(token.substring(3));
		bytes[bytes.length - 1] ^= 1;
		assertThatThrownBy(() -> encryptor.decrypt("v1:" + Base64.getEncoder().encodeToString(bytes))).isInstanceOf(IllegalStateException.class);
		var other = new Encryptor(Base64.getEncoder().encodeToString(new byte[32]).replace('A', 'B'));
		assertThatThrownBy(() -> other.decrypt(token)).isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> new Encryptor(Base64.getEncoder().encodeToString(new byte[16]))).isInstanceOf(IllegalStateException.class);
	}

}
