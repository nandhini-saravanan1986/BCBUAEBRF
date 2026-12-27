package com.bornfire.brf.services;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.servlet.error.DefaultErrorAttributes;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;

/** Adds the values that templates/error.html shows, and logs system errors under the number the user sees. */
@Component
public class ErrorPageAttributes extends DefaultErrorAttributes {

	private static final Logger logger = LoggerFactory.getLogger(ErrorPageAttributes.class);

	@Override
	public Map<String, Object> getErrorAttributes(WebRequest webRequest, boolean includeStackTrace) {
		Map<String, Object> attributes = super.getErrorAttributes(webRequest, includeStackTrace);
		Throwable error = getError(webRequest);
		int status = (Integer) attributes.get("status");
		if (status > 599) {
			// Spring gives 999 when somebody opens /error directly
			status = 404;
			attributes.put("status", status);
		}
		attributes.put("noData", error instanceof NoDataException);
		if (error instanceof ResponseStatusException) {
			attributes.put("reason", ((ResponseStatusException) error).getReason());
		}
		if (status >= 500) {
			attributes.put("errorNumber", log(String.valueOf(attributes.get("path")), error));
		}
		return attributes;
	}

	/** Writes the error to the log and returns the number to show to the user. */
	public static String log(String where, Throwable error) {
		String number = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMdd-HHmmss")) + "-"
				+ ThreadLocalRandom.current().nextInt(100, 1000);
		logger.error("Error number {} at {}", number, where, error);
		return number;
	}
}
