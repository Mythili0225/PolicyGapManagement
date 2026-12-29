package com.policygapmanagement.security;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

import com.policygapmanagement.entity.Officer;

/** The officer kept in the session. Spring Security removes the password hash after sign-in. */
public class OfficerDetails extends User {

	private static final long serialVersionUID = 1L;

	private final long officerId;

	OfficerDetails(Officer officer) {
		super(officer.getLoginName(), officer.getPasswordHash(),
				AuthorityUtils.createAuthorityList("ROLE_" + officer.getRole().name()));
		this.officerId = officer.getId();
	}

	public long getOfficerId() {
		return officerId;
	}

}
