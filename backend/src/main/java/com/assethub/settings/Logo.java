package com.assethub.settings;

/** The company logo: PNG or JPEG bytes and their media type. */
public record Logo(byte[] bytes, String type) {
}
