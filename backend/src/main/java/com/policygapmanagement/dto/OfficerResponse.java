package com.policygapmanagement.dto;

import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.OfficerRole;
import com.policygapmanagement.entity.Officer;

/** The signed-in officer. */
public record OfficerResponse(Long officerId, OfficerRole role, LocalizedName name) {

	public static OfficerResponse of(Officer officer) {
		return new OfficerResponse(officer.getId(), officer.getRole(), officer.getOfficerName());
	}

}
