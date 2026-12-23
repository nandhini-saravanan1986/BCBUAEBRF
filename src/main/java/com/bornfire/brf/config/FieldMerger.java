package com.bornfire.brf.config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public class FieldMerger {

	// Copies every non-null field of the posted object onto the stored object, so fields missing in the form keep their stored value
	public static void merge(Object posted, Object stored) {

		for (Field field : posted.getClass().getDeclaredFields()) {

			if (Modifier.isStatic(field.getModifiers())) {
				continue;
			}

			try {
				field.setAccessible(true);
				Object value = field.get(posted);

				if (value != null) {
					field.set(stored, value);
				}
			} catch (IllegalAccessException e) {
				e.printStackTrace();
			}
		}
	}
}
