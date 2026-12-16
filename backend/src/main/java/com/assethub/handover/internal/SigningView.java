package com.assethub.handover.internal;

import java.time.OffsetDateTime;

import com.assethub.handover.Bast;

/** A BAST as its receiver sees it through the signing link. {@code expired}: the link can no longer be used to sign. */
public record SigningView(long id, String number, String status, Bast content, OffsetDateTime createdAt,
		OffsetDateTime expiresAt, boolean expired, OffsetDateTime signedAt, String sha256) {
}
