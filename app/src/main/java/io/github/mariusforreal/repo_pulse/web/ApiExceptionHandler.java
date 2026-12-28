package io.github.mariusforreal.repo_pulse.web;

import java.net.URI;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import io.github.mariusforreal.repo_pulse.github.RateLimitedException;
import io.github.mariusforreal.repo_pulse.github.RepoNotFoundException;
import io.github.mariusforreal.repo_pulse.github.UpstreamException;
import jakarta.validation.ConstraintViolationException;

/**
 * Every error leaves the API as an RFC 9457 problem document with a stable shape.
 * Details of internal failures are logged, never returned to the caller.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(RepoNotFoundException.class)
	ProblemDetail notFound(RepoNotFoundException ex) {
		return problem(HttpStatus.NOT_FOUND, "Repository not found", ex.getMessage(), "repo-not-found");
	}

	@ExceptionHandler(RateLimitedException.class)
	ResponseEntity<ProblemDetail> rateLimited(RateLimitedException ex) {
		ProblemDetail body = problem(HttpStatus.TOO_MANY_REQUESTS, "Upstream rate limit reached",
				"GitHub is rate limiting this service. Try again shortly.", "rate-limited");
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.header(HttpHeaders.RETRY_AFTER, String.valueOf(Math.max(1, ex.getRetryAfter().toSeconds())))
				.body(body);
	}

	@ExceptionHandler(UpstreamException.class)
	ProblemDetail upstream(UpstreamException ex) {
		log.warn("Upstream failure: {}", ex.getMessage(), ex);
		return problem(HttpStatus.BAD_GATEWAY, "Upstream unavailable",
				"The GitHub API could not be reached. Please try again.", "upstream-unavailable");
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ProblemDetail invalid(ConstraintViolationException ex) {
		String detail = ex.getConstraintViolations().stream()
				.map(v -> v.getPropertyPath().toString().replaceAll("^.*\\.", "") + " " + v.getMessage())
				.sorted().collect(Collectors.joining("; "));
		return problem(HttpStatus.BAD_REQUEST, "Invalid request", detail, "invalid-request");
	}

	@ExceptionHandler(IllegalArgumentException.class)
	ProblemDetail illegalArgument(IllegalArgumentException ex) {
		return problem(HttpStatus.BAD_REQUEST, "Invalid request", ex.getMessage(), "invalid-request");
	}

	@Override
	protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
			HttpHeaders headers, org.springframework.http.HttpStatusCode status,
			org.springframework.web.context.request.WebRequest request) {
		String detail = ex.getParameterValidationResults().stream()
				.flatMap(r -> r.getResolvableErrors().stream()
						.map(e -> r.getMethodParameter().getParameterName() + " " + e.getDefaultMessage()))
				.sorted().collect(Collectors.joining("; "));
		return ResponseEntity.badRequest().body(problem(HttpStatus.BAD_REQUEST, "Invalid request", detail,
				"invalid-request"));
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail unexpected(Exception ex) {
		log.error("Unhandled exception", ex);
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
				"Something went wrong. Please try again later.", "internal-error");
	}

	private static ProblemDetail problem(HttpStatus status, String title, String detail, String type) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(title);
		problem.setType(URI.create("https://repo-pulse.dev/problems/" + type));
		return problem;
	}

}
