package com.policygapmanagement.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import com.policygapmanagement.common.LocalizedName;
import com.policygapmanagement.common.OfficerRole;

/** Security officer. Preloaded and read-only. */
@Entity
@Immutable
@Table(name = "officer")
public class Officer {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "officer_id")
	private Long id;

	@Column(name = "login_name", nullable = false, updatable = false, length = 80)
	private String loginName;

	@Column(name = "password_hash", nullable = false, updatable = false, length = 255)
	private String passwordHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, updatable = false, length = 32)
	private OfficerRole role;

	@Column(name = "active", nullable = false, updatable = false)
	private boolean active;

	@Column(name = "officer_name", updatable = false, length = 120)
	private String officerName;

	@Column(name = "officer_name_ja", updatable = false, length = 120)
	private String officerNameJa;

	/** For Hibernate. */
	protected Officer() {
	}

	public Long getId() {
		return id;
	}

	public String getLoginName() {
		return loginName;
	}

	/** Falls back to the login name. */
	public LocalizedName getOfficerName() {
		return LocalizedName.of(officerName, officerNameJa, loginName);
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public OfficerRole getRole() {
		return role;
	}

	public boolean isActive() {
		return active;
	}

}
