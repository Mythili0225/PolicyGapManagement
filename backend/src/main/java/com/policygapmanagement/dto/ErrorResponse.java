package com.policygapmanagement.dto;

import com.policygapmanagement.exception.ErrorCode;

/** Body of every API error. The browser translates the message key. */
public record ErrorResponse(ErrorCode code, String messageKey, String traceId) {
}
