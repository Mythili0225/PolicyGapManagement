package com.policygapmanagement.repository;

import java.util.List;

import org.springframework.data.repository.Repository;

import com.policygapmanagement.entity.Rule;

/** Rules are preloaded. Change a loaded rule inside a transaction to update it. */
public interface RuleRepository extends Repository<Rule, Long> {

	List<Rule> findByPolicyId(Long policyId);

}
