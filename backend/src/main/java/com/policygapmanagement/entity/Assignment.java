package com.policygapmanagement.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

import com.policygapmanagement.common.LocalizedName;

/** Employee, device, client and project under review. Preloaded and read-only. */
@Entity
@Immutable
@Table(name = "assignment")
public class Assignment {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "assignment_id")
	private Long id;

	@Column(name = "employee_ref", nullable = false, updatable = false, length = 40)
	private String employeeRef;

	@Column(name = "employee_name", nullable = false, updatable = false, length = 120)
	private String employeeName;

	@Column(name = "employee_name_ja", updatable = false, length = 120)
	private String employeeNameJa;

	@Column(name = "device_ref", nullable = false, updatable = false, length = 40)
	private String deviceRef;

	@Column(name = "client_ref", nullable = false, updatable = false, length = 40)
	private String clientRef;

	@Column(name = "project_ref", nullable = false, updatable = false, length = 40)
	private String projectRef;

	@Column(name = "project_name", updatable = false, length = 120)
	private String projectName;

	@Column(name = "project_name_ja", updatable = false, length = 120)
	private String projectNameJa;

	@Column(name = "start_date", nullable = false, updatable = false)
	private LocalDate startDate;

	@Column(name = "end_date", updatable = false)
	private LocalDate endDate;

	/** For Hibernate. */
	protected Assignment() {
	}

	public Long getId() {
		return id;
	}

	public String getEmployeeRef() {
		return employeeRef;
	}

	/** Falls back to the employee reference. */
	public LocalizedName getEmployeeName() {
		return LocalizedName.of(employeeName, employeeNameJa, employeeRef);
	}

	public String getDeviceRef() {
		return deviceRef;
	}

	public String getClientRef() {
		return clientRef;
	}

	public String getProjectRef() {
		return projectRef;
	}

	/** Falls back to the project reference. */
	public LocalizedName getProjectName() {
		return LocalizedName.of(projectName, projectNameJa, projectRef);
	}

	public LocalDate getStartDate() {
		return startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

}
