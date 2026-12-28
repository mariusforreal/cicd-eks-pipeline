package io.github.mariusforreal.repo_pulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** The endpoints Kubernetes, Prometheus and the browser rely on. */
@SpringBootTest(properties = {
		// Spring Boot switches metric exporters off in tests; this test is about the exporter, so turn it back on.
		"management.defaults.metrics.export.enabled=true",
		"management.prometheus.metrics.export.enabled=true" })
@AutoConfigureMockMvc
@Import(StubRepoSourceConfig.class)
class PlatformEndpointsTest {

	@Autowired
	MockMvc mvc;

	@Test
	void infoEndpointReportsTheBuild() throws Exception {
		mvc.perform(get("/api/v1/info"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name", equalTo("repo-pulse")))
				.andExpect(jsonPath("$.version").exists())
				.andExpect(jsonPath("$.commit").exists())
				.andExpect(jsonPath("$.instance").exists());
	}

	@Test
	void everyResponseCarriesSecurityHeaders() throws Exception {
		mvc.perform(get("/"))
				.andExpect(header().string("X-Content-Type-Options", "nosniff"))
				.andExpect(header().string("X-Frame-Options", "DENY"))
				.andExpect(header().string("Referrer-Policy", "no-referrer"))
				.andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
				.andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")));
	}

	@Test
	void landingPageAndAssetsAreServed() throws Exception {
		// MockMvc does not follow the welcome-page forward, so request the page itself for its content.
		mvc.perform(get("/")).andExpect(status().isOk());
		mvc.perform(get("/index.html")).andExpect(status().isOk())
				.andExpect(content().string(containsString("RepoPulse")));
		mvc.perform(get("/css/app.css")).andExpect(status().isOk());
		mvc.perform(get("/js/app.js")).andExpect(status().isOk());
	}

	@Test
	void landingPageUsesNoInlineScriptsOrStyles() throws Exception {
		String html = mvc.perform(get("/index.html")).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
		// Guard against a vacuous pass: the page must really have been read.
		assertTrue(html.contains("<script src=\"/js/app.js\""), "the page body was not read");
		assertFalse(html.matches("(?s).*<script(?![^>]*\\bsrc=)[^>]*>.*"), "inline <script> would be blocked by the CSP");
		assertFalse(html.contains(" style=\""), "inline style would be blocked by the CSP");
		assertFalse(html.matches("(?s).*\\son[a-z]+=\".*"), "inline event handlers would be blocked by the CSP");
	}

	@Test
	void healthProbesAreExposed() throws Exception {
		mvc.perform(get("/actuator/health/liveness"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status", equalTo("UP")));
		mvc.perform(get("/actuator/health/readiness"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status", equalTo("UP")));
	}

	@Test
	void prometheusMetricsAreExposedWithTheApplicationTag() throws Exception {
		mvc.perform(get("/actuator/prometheus"))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("jvm_memory_used_bytes")))
				.andExpect(content().string(containsString("application=\"repo-pulse\"")));
	}

	@Test
	void actuatorDoesNotExposeSensitiveEndpoints() throws Exception {
		mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
		mvc.perform(get("/actuator/heapdump")).andExpect(status().isNotFound());
		mvc.perform(get("/actuator/beans")).andExpect(status().isNotFound());
	}

}
