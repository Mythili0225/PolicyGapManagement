package com.policygapmanagement.entity;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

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

	@Column(name = "device_ref", nullable = false, updatable = false, length = 40)
	private String deviceRef;

	@Column(name = "client_ref", nullable = false, updatable = false, length = 40)
	private String clientRef;

	@Column(name = "project_ref", nullable = false, updatable = false, length = 40)
	private String projectRef;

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

	public String getEmployeeName() {
		return employeeName;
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

	public LocalDate getStartDate() {
		return startDate;
	}

	public LocalDate getEndDate() {
		return endDate;
	}

}
