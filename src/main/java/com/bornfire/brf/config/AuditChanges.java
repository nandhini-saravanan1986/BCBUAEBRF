package com.bornfire.brf.config;

import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

// Builds the change details of an audit row, in the form the Service Audit popup reads
public class AuditChanges {

	// The CHANGE_DETAILS column holds 2000 characters, a longer row is not saved at all
	private static final int LIMIT = 1900;

	// The listed fields that differ, pass null as before for an add and null as after for a delete
	public static Map<String, String> diff(Object before, Object after, String... fields) {
		Map<String, String> changes = new LinkedHashMap<>();
		for (String field : fields) {
			add(changes, field, read(before, field), read(after, field));
		}
		return changes;
	}

	public static void add(Map<String, String> changes, String field, Object oldValue, Object newValue) {
		String oldText = text(oldValue);
		String newText = text(newValue);
		if (oldText.equals(newText)) {
			return;
		}

		String value = "OldValue: " + oldText + ", NewValue: " + newText;

		int length = field.length() + value.length();
		for (Map.Entry<String, String> entry : changes.entrySet()) {
			length += entry.getKey().length() + entry.getValue().length() + 7;
		}
		if (length <= LIMIT) {
			changes.put(field, value);
		}
	}

	private static String text(Object value) {
		if (value == null || value.toString().trim().isEmpty()) {
			return "-";
		}
		if (value instanceof Date) {
			return new SimpleDateFormat("dd-MM-yyyy").format((Date) value);
		}
		// The popup cannot show commas, pipes or line breaks, and it must not receive HTML tags
		String text = value.toString().replace(",", " /").replace('<', '(').replace('>', ')').replaceAll("[|\\r\\n]+", " ").trim();
		return text.length() > 200 ? text.substring(0, 200) : text;
	}

	private static Object read(Object source, String name) {
		if (source == null) {
			return null;
		}
		try {
			Field field = source.getClass().getDeclaredField(name);
			field.setAccessible(true);
			return field.get(source);
		} catch (NoSuchFieldException | IllegalAccessException e) {
			e.printStackTrace();
			return null;
		}
	}
}
