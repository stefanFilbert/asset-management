package com.assethub.shared.web;

import java.util.List;

/** List endpoint response shape (SRS §7.2). {@code page} is zero-based. */
public record PageResponse<T>(List<T> items, int page, int size, long total) {
}
