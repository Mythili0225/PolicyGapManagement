package com.policygapmanagement.dto;

/** Input of A02. Missing values are answered like wrong ones, so there are no field errors. */
public record LoginRequest(String loginName, String password) {

	/** Keeps the password out of logs. */
	@Override
	public String toString() {
		return "LoginRequest[hidden]";
	}

}
