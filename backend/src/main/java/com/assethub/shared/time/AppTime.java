package com.assethub.shared.time;

import java.time.ZoneId;

/** Business time zone (SRS §2.4). Store timestamps as timestamptz; use this zone for dates shown to users and month boundaries. */
public final class AppTime {

	public static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");

	private AppTime() {
	}

}
