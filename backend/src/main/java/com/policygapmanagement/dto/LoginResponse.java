package com.policygapmanagement.dto;

/** Output of A02. The token replaces the one used to sign in. */
public record LoginResponse(OfficerResponse officer, String csrfToken) {
}
