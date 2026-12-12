package io.github.lucyechkaaa.jfinance.transaction.dto;

import io.github.lucyechkaaa.jfinance.account.Account;
import io.github.lucyechkaaa.jfinance.common.money.Money;
import io.github.lucyechkaaa.jfinance.transaction.FinancialTransaction;
import io.github.lucyechkaaa.jfinance.transaction.TransactionType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;

/** Request and response bodies of the transactions API. */
public final class TransactionDtos {

	private TransactionDtos() {
	}

	/**
	 * Stored balance of an account next to the balance recalculated from the ledger.
	 *
	 * @param accountId     account
	 * @param storedBalance balance column of the account
	 * @param ledgerBalance credits minus debits from the transaction ledger
	 * @param consistent    whether both values are equal
	 */
	public record BalanceReport(
			Long accountId, Money storedBalance, Money ledgerBalance, boolean consistent) {

		/** Builds a report and derives {@code consistent} from the two balances. */
		public static BalanceReport of(Long accountId, Money storedBalance, Money ledgerBalance) {
			return new BalanceReport(
					accountId, storedBalance, ledgerBalance, storedBalance.equals(ledgerBalance));
		}
	}

	/**
	 * Read model of a ledger record. Built inside a transaction, so lazy associations are already
	 * resolved when it reaches the web layer.
	 */
	public record TransactionView(
			Long id,
			TransactionType type,
			Long fromAccountId,
			String fromUsername,
			Money debit,
			Long toAccountId,
			String toUsername,
			Money credit,
			BigDecimal exchangeRate,
			String description,
			Long reversalOfId,
			String initiatedBy,
			Instant createdAt) {

		/** Maps a ledger record; must be called inside a transaction (lazy associations). */
		public static TransactionView from(FinancialTransaction tx) {
			return new TransactionView(
					tx.getId(),
					tx.getType(),
					tx.getSourceAccount().map(Account::getId).orElse(null),
					tx.getSourceAccount().map(a -> a.getOwner().getUsername()).orElse(null),
					tx.getDebit().orElse(null),
					tx.getTargetAccount().map(Account::getId).orElse(null),
					tx.getTargetAccount().map(a -> a.getOwner().getUsername()).orElse(null),
					tx.getCredit().orElse(null),
					tx.getExchangeRate().orElse(null),
					tx.getDescription().orElse(null),
					tx.getReversalOf().map(FinancialTransaction::getId).orElse(null),
					tx.getInitiatedBy().getUsername(),
					tx.getCreatedAt());
		}
	}

	/**
	 * Money movement request.
	 *
	 * @param fromCurrency currency of the sender's account to debit
	 * @param toUsername   recipient; may be the sender themself for a currency exchange
	 * @param toCurrency   currency of the recipient's account; defaults to {@code fromCurrency}
	 * @param amount       amount in {@code fromCurrency}
	 * @param description  optional free-text note shown in the history
	 */
	public record TransferRequest(
			@NotNull Currency fromCurrency,
			@NotBlank String toUsername,
			Currency toCurrency,
			@NotNull @Positive
			@Digits(integer = Money.MAX_INTEGER_DIGITS, fraction = Money.MAX_FRACTION_DIGITS)
			BigDecimal amount,
			@Size(max = FinancialTransaction.MAX_DESCRIPTION_LENGTH) String description) {

		/** Target currency, defaulting to the source currency. */
		public Currency effectiveToCurrency() {
			return toCurrency != null ? toCurrency : fromCurrency;
		}
	}
}
