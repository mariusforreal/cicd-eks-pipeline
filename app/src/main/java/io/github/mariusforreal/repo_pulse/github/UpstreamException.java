package io.github.mariusforreal.repo_pulse.github;

/** The GitHub API failed, timed out or could not be reached. */
public class UpstreamException extends RuntimeException {

	public UpstreamException(String message, Throwable cause) {
		super(message, cause);
	}

	public UpstreamException(String message) {
		super(message);
	}

}
