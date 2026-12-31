package com.policygapmanagement.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

import com.policygapmanagement.exception.ErrorCode;

/**
 * Body of every API error. The browser translates the message key.
 *
 * @param revision only for STALE: the current revision of the review
 * @param fields only for POLICY and REQUEST, if known: names of the rejected fields, or codes of the rejected
 * controls
 */
@JsonInclude(Include.NON_NULL)
public record ErrorResponse(ErrorCode code, String messageKey, String traceId, Long revision, List<String> fields) {
}
