package com.bornfire.brf.services;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The report has no rows for the asked date. The error page shows the reason to the user. */
public class NoDataException extends ResponseStatusException {

	private static final long serialVersionUID = 1L;

	public NoDataException(String reason) {
		super(HttpStatus.NOT_FOUND, reason);
	}
}
