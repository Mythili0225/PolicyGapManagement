package com.policygapmanagement.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.exception.ApiErrors;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Access rules only. Needs no database. */
@WebMvcTest(controllers = SecurityConfigTest.ProbeController.class,
		excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({ SecurityConfig.class, ApiErrors.class, SecurityConfigTest.ProbeController.class })
class SecurityConfigTest {

	@Autowired
	private MockMvc mvc;

	/** Needed by WebConfig. No request here gets that far. */
	@MockitoBean
	private SessionService sessions;

	@Test
	void rejectsAnonymousRequests() throws Exception {
		mvc.perform(get("/probe")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/reviews")).andExpect(status().isUnauthorized());
		mvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
	}

	@Test
	@WithMockUser
	void allowsAuthenticatedRequests() throws Exception {
		mvc.perform(get("/probe")).andExpect(status().isOk());
	}

	@Test
	@WithMockUser(roles = "OTHER")
	void apiRequiresTheOfficerRole() throws Exception {
		mvc.perform(get("/api/v1/probe")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("DENIED"));
	}

	@Test
	@WithMockUser
	void requiresCsrfTokenOnWrites() throws Exception {
		mvc.perform(post("/probe")).andExpect(status().isForbidden());
		mvc.perform(post("/probe").with(csrf())).andExpect(status().isOk());
	}

	@RestController
	static class ProbeController {

		@GetMapping("/probe")
		String read() {
			return "ok";
		}

		@PostMapping("/probe")
		String write() {
			return "ok";
		}

	}

}
