package com.policygapmanagement.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Setting;

/** Draft and initial device values. */
public interface SettingRepository extends Repository<Setting, Long> {

	<S extends Setting> List<S> saveAll(Iterable<S> settings);

	@EntityGraph(attributePaths = "rule")
	List<Setting> findByReviewId(Long reviewId);

}
