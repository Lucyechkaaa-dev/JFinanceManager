package io.github.lucyechkaaa.jfinance.common.exception;

import io.github.lucyechkaaa.jfinance.common.money.Money;

/**
 * All application exceptions in one place. Expected business errors extend
 * {@link DomainException}; each subclass maps to one HTTP status in {@code GlobalExceptionHandler},
 * so services never deal with HTTP concerns.
 */
public final class Exceptions {

	private Exceptions() {
	}

	/** Base class for all expected business errors. */
	public abstract static class DomainException extends RuntimeException {

		protected DomainException(String message) {
			super(message);
		}
	}

	/** Request parameter has an unsupported or malformed value (HTTP 400). */
	public static class BadRequestException extends DomainException {

		public BadRequestException(String message) {
			super(message);
		}
	}

	/** Request is well-formed but violates a business rule (HTTP 422). */
	public static class BusinessRuleException extends DomainException {

		public BusinessRuleException(String message) {
			super(message);
		}
	}

	/** Request conflicts with the current state, e.g. duplicate username (HTTP 409). */
	public static class ConflictException extends DomainException {

		public ConflictException(String message) {
			super(message);
		}
	}

	/** Authenticated user is not allowed to perform the operation (HTTP 403). */
	public static class ForbiddenOperationException extends DomainException {

		public ForbiddenOperationException(String message) {
			super(message);
		}
	}

	/** Requested resource does not exist (HTTP 404). */
	public static class NotFoundException extends DomainException {

		public NotFoundException(String message) {
			super(message);
		}
	}

	/** Account balance is lower than the requested debit (HTTP 422). */
	public static class InsufficientFundsException extends BusinessRuleException {

		public InsufficientFundsException(Money balance, Money requested) {
			super("Insufficient funds: balance %s, requested %s".formatted(balance, requested));
		}
	}

	/** A required external system (e.g. NBU rates API) is unavailable (HTTP 503). */
	public static class ExternalServiceException extends RuntimeException {

		public ExternalServiceException(String message, Throwable cause) {
			super(message, cause);
		}
	}
}
