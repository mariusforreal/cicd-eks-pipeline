package io.github.mariusforreal.repo_pulse.web;

import java.io.IOException;
import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * A small fixed-window rate limiter for the API, keyed by client IP. It protects the shared
 * GitHub quota from a single noisy client. It is per-pod: with N replicas the effective limit
 * is N times higher, which is acceptable for protection (an edge limiter would be stricter).
 */
@Component
@EnableScheduling
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

	private static final long WINDOW_SECONDS = 60;

	private final Clock clock;
	private final int limitPerWindow;
	private final Map<String, Window> windows = new ConcurrentHashMap<>();

	public RateLimitFilter(Clock clock, @Value("${repopulse.rate-limit.per-minute:60}") int limitPerWindow) {
		this.clock = clock;
		this.limitPerWindow = limitPerWindow;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !request.getRequestURI().startsWith("/api/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		long windowId = clock.instant().getEpochSecond() / WINDOW_SECONDS;
		// server.forward-headers-strategy=native makes this the real client address behind the load balancer.
		String client = request.getRemoteAddr();
		Window window = windows.compute(client, (k, w) -> w == null || w.id != windowId ? new Window(windowId) : w);

		int used = window.count.incrementAndGet();
		response.setHeader("X-RateLimit-Limit", String.valueOf(limitPerWindow));
		response.setHeader("X-RateLimit-Remaining", String.valueOf(Math.max(0, limitPerWindow - used)));

		if (used > limitPerWindow) {
			long retryAfter = WINDOW_SECONDS - (clock.instant().getEpochSecond() % WINDOW_SECONDS);
			response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
			response.setHeader("Retry-After", String.valueOf(retryAfter));
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.getWriter().write("{\"type\":\"https://repo-pulse.dev/problems/client-rate-limited\","
					+ "\"title\":\"Too many requests\",\"status\":429,"
					+ "\"detail\":\"You are sending requests too quickly. Please slow down.\"}");
			return;
		}
		chain.doFilter(request, response);
	}

	/** Drops counters for windows that have ended, so the map cannot grow without bound. */
	@Scheduled(fixedDelay = 120_000)
	void evictExpired() {
		long current = clock.instant().getEpochSecond() / WINDOW_SECONDS;
		for (Iterator<Window> it = windows.values().iterator(); it.hasNext();) {
			if (it.next().id < current) {
				it.remove();
			}
		}
	}

	private static final class Window {
		final long id;
		final java.util.concurrent.atomic.AtomicInteger count = new java.util.concurrent.atomic.AtomicInteger();

		Window(long id) {
			this.id = id;
		}
	}

}
