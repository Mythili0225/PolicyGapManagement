package com.policygapmanagement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Output of A01. The officer is left out when nobody is signed in. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SessionResponse(boolean signedIn, String csrfToken, OfficerResponse officer) {
}
