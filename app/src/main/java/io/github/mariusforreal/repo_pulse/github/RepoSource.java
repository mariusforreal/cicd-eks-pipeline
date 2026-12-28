package io.github.mariusforreal.repo_pulse.github;

/** Where repository data comes from. An interface so the service can be tested without any network. */
public interface RepoSource {

	/**
	 * @throws RepoNotFoundException if the repository does not exist or is private
	 * @throws RateLimitedException  if the upstream rate limit is exhausted
	 * @throws UpstreamException     for any other upstream failure, including timeouts
	 */
	RepoDetails fetch(String owner, String name);

}
