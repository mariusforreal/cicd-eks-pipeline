package io.github.mariusforreal.repo_pulse.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFilterTest {

	/** A clock the test can move forward. */
	static final class MutableClock extends Clock {
		private final AtomicReference<Instant> now;

		MutableClock(Instant start) {
			this.now = new AtomicReference<>(start);
		}

		void advanceSeconds(long seconds) {
			now.updateAndGet(i -> i.plusSeconds(seconds));
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("UTC");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now.get();
		}
	}

	private static MockHttpServletResponse call(RateLimitFilter filter, String uri, String ip) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
		request.setRequestURI(uri);
		request.setRemoteAddr(ip);
		MockHttpServletResponse response = new MockHttpServletResponse();
		filter.doFilter(request, response, new MockFilterChain());
		return response;
	}

	@Test
	void allowsRequestsUpToTheLimitThenReturns429() throws Exception {
		RateLimitFilter filter = new RateLimitFilter(new MutableClock(Instant.parse("2026-12-28T12:00:10Z")), 3);

		for (int i = 0; i < 3; i++) {
			assertEquals(200, call(filter, "/api/v1/repos/a/b", "1.1.1.1").getStatus());
		}
		MockHttpServletResponse limited = call(filter, "/api/v1/repos/a/b", "1.1.1.1");
		assertEquals(429, limited.getStatus());
		assertEquals("50", limited.getHeader("Retry-After"));
		assertTrue(limited.getContentAsString().contains("client-rate-limited"));
		assertEquals("0", limited.getHeader("X-RateLimit-Remaining"));
	}

	@Test
	void reportsRemainingQuotaOnEachResponse() throws Exception {
		RateLimitFilter filter = new RateLimitFilter(new MutableClock(Instant.parse("2026-12-28T12:00:00Z")), 5);
		assertEquals("4", call(filter, "/api/v1/info", "1.1.1.1").getHeader("X-RateLimit-Remaining"));
		assertEquals("3", call(filter, "/api/v1/info", "1.1.1.1").getHeader("X-RateLimit-Remaining"));
		assertEquals("5", call(filter, "/api/v1/info", "1.1.1.1").getHeader("X-RateLimit-Limit"));
	}

	@Test
	void clientsAreCountedSeparately() throws Exception {
		RateLimitFilter filter = new RateLimitFilter(new MutableClock(Instant.parse("2026-12-28T12:00:00Z")), 1);
		assertEquals(200, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
		assertEquals(429, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
		assertEquals(200, call(filter, "/api/v1/info", "2.2.2.2").getStatus());
	}

	@Test
	void theLimitResetsInTheNextWindow() throws Exception {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
		RateLimitFilter filter = new RateLimitFilter(clock, 1);
		assertEquals(200, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
		assertEquals(429, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
		clock.advanceSeconds(61);
		assertEquals(200, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
	}

	@Test
	void nonApiPathsAreNeverLimited() throws Exception {
		RateLimitFilter filter = new RateLimitFilter(new MutableClock(Instant.parse("2026-12-28T12:00:00Z")), 1);
		for (int i = 0; i < 5; i++) {
			MockHttpServletResponse response = call(filter, "/actuator/health", "1.1.1.1");
			assertEquals(200, response.getStatus());
			assertEquals(null, response.getHeader("X-RateLimit-Limit"));
		}
	}

	@Test
	void expiredWindowsAreEvicted() throws Exception {
		MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
		RateLimitFilter filter = new RateLimitFilter(clock, 1);
		call(filter, "/api/v1/info", "1.1.1.1");
		call(filter, "/api/v1/info", "2.2.2.2");

		clock.advanceSeconds(300);
		filter.evictExpired();

		// After eviction both clients start fresh, so each gets one more request in the new window.
		assertEquals(200, call(filter, "/api/v1/info", "1.1.1.1").getStatus());
		assertEquals(200, call(filter, "/api/v1/info", "2.2.2.2").getStatus());
		assertNotNull(filter);
	}

}
