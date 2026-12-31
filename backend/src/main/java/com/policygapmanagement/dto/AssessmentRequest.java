package com.policygapmanagement.dto;

import java.util.EnumMap;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import tools.jackson.databind.JsonNode;

import com.policygapmanagement.common.ControlCode;

/**
 * Input of A07: what IT reported. Everything may be missing, which makes a draft. The result is never part of
 * the input: the server compares the values itself.
 *
 * @param source where IT obtained the values
 * @param observedAt ISO 8601 with an offset
 */
public record AssessmentRequest(String source, String observedAt, Values values) {

	/** Values by control code. An unknown or repeated code makes the whole request unreadable. */
	public static final class Values {

		private final Map<ControlCode, String> reported = new EnumMap<>(ControlCode.class);

		@JsonAnySetter
		void add(String code, JsonNode value) {
			ControlCode control = ControlCode.valueOf(code);
			boolean empty = value == null || value.isNull();
			if (!empty && !value.isString() && !value.isNumber()) {
				throw new IllegalArgumentException("Neither text nor a number: " + code);
			}
			if (reported.containsKey(control)) {
				throw new IllegalArgumentException("Repeated: " + code);
			}
			reported.put(control, empty ? null : value.asString());
		}

		/** Null if IT did not report the control. */
		public String get(ControlCode control) {
			return reported.get(control);
		}

	}

}
