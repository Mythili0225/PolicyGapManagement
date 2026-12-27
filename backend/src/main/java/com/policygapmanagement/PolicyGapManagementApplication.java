package com.policygapmanagement;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * The default user is excluded because Spring Boot would otherwise create one and log its password.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class PolicyGapManagementApplication {

	public static void main(String[] args) {
		SpringApplication.run(PolicyGapManagementApplication.class, args);
	}

}
