package com.assethub.asset;

/** One asset of {@link AssetApi#createAll}: its new tag, or the error that kept it from being created. */
public record CreateOutcome(String tag, RuntimeException error) {

	public static CreateOutcome created(String tag) {
		return new CreateOutcome(tag, null);
	}

	public static CreateOutcome failed(RuntimeException error) {
		return new CreateOutcome(null, error);
	}

}
