package io.github.mariusforreal.repo_pulse.github;

import java.time.Duration;

/** GitHub's rate limit for this service is used up; callers should retry after the given delay. */
public class RateLimitedException extends RuntimeException {

	private final Duration retryAfter;

	public RateLimitedException(Duration retryAfter) {
		super("The GitHub API rate limit has been reached");
		this.retryAfter = retryAfter;
	}

	public Duration getRetryAfter() {
		return retryAfter;
	}

}
