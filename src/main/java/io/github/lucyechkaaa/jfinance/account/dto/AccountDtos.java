package io.github.lucyechkaaa.jfinance.account.dto;

import io.github.lucyechkaaa.jfinance.account.Account;
import io.github.lucyechkaaa.jfinance.common.money.Money;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Currency;

/** Request and response bodies of the accounts API. */
public final class AccountDtos {

	private AccountDtos() {
	}

	/** Public view of an account. */
	public record AccountResponse(Long id, Money balance, Instant createdAt) {

		/** Maps the entity to its public view. */
		public static AccountResponse from(Account account) {
			return new AccountResponse(
					account.getId(), account.getBalance(), account.getCreatedAt());
		}
	}

	/** Request to open an account in an ISO 4217 currency, e.g. {@code "USD"}. */
	public record OpenAccountRequest(@NotNull Currency currency) {
	}
}
