package com.policygapmanagement.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.policygapmanagement.repository.OfficerRepository;

/** Checks sign-ins against the active accounts in the officer table. */
@Configuration(proxyBeanMethods = false)
public class AuthenticationConfig {

	/** Reads hashes with an algorithm prefix, such as {bcrypt}. */
	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	@Bean
	UserDetailsService officerDetailsService(OfficerRepository officers) {
		return loginName -> officers.findByLoginNameAndActiveTrue(loginName)
			.map(OfficerDetails::new)
			.orElseThrow(() -> new UsernameNotFoundException("No active officer"));
	}

	/** An unknown account takes as long to reject as a wrong password, and gives the same error. */
	@Bean
	AuthenticationManager authenticationManager(UserDetailsService officers, PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(officers);
		provider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(provider);
	}

}
