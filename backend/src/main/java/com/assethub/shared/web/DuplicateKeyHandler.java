package com.assethub.shared.web;

import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** A unique constraint hit becomes 409 with {@code code: DUPLICATE} and the constraint name, so the UI can say which field. */
@RestControllerAdvice
class DuplicateKeyHandler {

	private static final Pattern CONSTRAINT = Pattern.compile("unique constraint \"([^\"]+)\"");

	@ExceptionHandler(DuplicateKeyException.class)
	ProblemDetail duplicate(DuplicateKeyException e) {
		var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "A record with this value already exists.");
		problem.setProperty("code", "DUPLICATE");
		var m = CONSTRAINT.matcher(String.valueOf(e.getMessage()));
		if (m.find()) {
			problem.setProperty("constraint", m.group(1));
		}
		return problem;
	}

}
