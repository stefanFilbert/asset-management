package com.assethub.shared.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** RFC 7807 errors with the stable {@code code} property from SRS §7.2. */
public final class Problems {

	private Problems() {
	}

	public static ErrorResponseException of(HttpStatus status, String code, String detail) {
		var problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setProperty("code", code);
		return new ErrorResponseException(status, problem, null);
	}

	public static ErrorResponseException notFound(String entity, Object id) {
		return of(HttpStatus.NOT_FOUND, "NOT_FOUND", entity + " " + id + " not found");
	}

}
