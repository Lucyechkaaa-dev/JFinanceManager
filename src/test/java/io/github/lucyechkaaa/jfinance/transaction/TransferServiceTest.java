package io.github.lucyechkaaa.jfinance.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.lucyechkaaa.jfinance.account.Account;
import io.github.lucyechkaaa.jfinance.account.AccountService;
import io.github.lucyechkaaa.jfinance.audit.AuditAction;
import io.github.lucyechkaaa.jfinance.audit.AuditEntry;
import io.github.lucyechkaaa.jfinance.audit.AuditService;
import io.github.lucyechkaaa.jfinance.common.exception.Exceptions.BusinessRuleException;
import io.github.lucyechkaaa.jfinance.common.exception.Exceptions.ForbiddenOperationException;
import io.github.lucyechkaaa.jfinance.common.exception.Exceptions.InsufficientFundsException;
import io.github.lucyechkaaa.jfinance.common.money.Money;
import io.github.lucyechkaaa.jfinance.exchange.Conversion;
import io.github.lucyechkaaa.jfinance.exchange.CurrencyConverter;
import io.github.lucyechkaaa.jfinance.transaction.dto.TransactionDtos.TransactionView;
import io.github.lucyechkaaa.jfinance.user.User;
import io.github.lucyechkaaa.jfinance.user.User.Role;
import io.github.lucyechkaaa.jfinance.user.User.UserStatus;
import io.github.lucyechkaaa.jfinance.user.UserService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/** Business rules of {@link TransferService} in isolation; collaborators are mocked. */
@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

	private static final Currency UAH = Currency.getInstance("UAH");
	private static final Currency USD = Currency.getInstance("USD");
	private static final long SAVED_TX_ID = 99L;
	private static final Instant NOW = Instant.parse("2026-11-26T12:00:00Z");

	@Mock
	private UserService userService;
	@Mock
	private AccountService accountService;
	@Mock
	private CurrencyConverter currencyConverter;
	@Mock
	private TransactionRepository transactionRepository;
	@Mock
	private AuditService auditService;

	private TransferService service;
	private User alice;
	private User bob;
	private Account aliceUah;
	private Account bobUah;

	@BeforeEach
	void setUp() {
		service = new TransferService(userService, accountService, currencyConverter,
				transactionRepository, auditService, Clock.fixed(NOW, ZoneOffset.UTC));
		alice = user(1L, "alice");
		bob = user(2L, "bob");
		aliceUah = account(10L, alice, UAH, "100.00");
		bobUah = account(20L, bob, UAH, "0");
	}

	@Test
	void sameCurrencyTransferDebitsCreditsAndAudits() {
		givenUsersAndAccounts(bobUah);
		when(currencyConverter.convert(Money.of("40", "UAH"), UAH))
				.thenReturn(new Conversion(Money.of("40", "UAH"), Money.of("40", "UAH"), null));
		when(transactionRepository.save(any())).thenAnswer(inv -> withId(inv.getArgument(0)));

		TransactionView view = service.transfer(command(UAH, new BigDecimal("40")));

		assertThat(view.type()).isEqualTo(TransactionType.TRANSFER);
		assertThat(aliceUah.getBalance()).isEqualTo(Money.of("60", "UAH"));
		assertThat(bobUah.getBalance()).isEqualTo(Money.of("40", "UAH"));
		ArgumentCaptor<AuditEntry.Builder> audit =
				ArgumentCaptor.forClass(AuditEntry.Builder.class);
		verify(auditService).record(audit.capture());
		AuditEntry entry = audit.getValue().at(NOW).build();
		assertThat(entry.getActor()).isEqualTo("alice");
		assertThat(entry.getAction()).isEqualTo(AuditAction.TRANSFER);
		assertThat(entry.getDetails()).isEqualTo("40.00 UAH -> bob 40.00 UAH");
		assertThat(entry.isSuccess()).isTrue();
	}

	@Test
	void crossCurrencyCreditsConvertedAmountAndStoresRate() {
		Account bobUsd = account(21L, bob, USD, "0");
		givenUsersAndAccounts(bobUsd);
		when(currencyConverter.convert(Money.of("80", "UAH"), USD)).thenReturn(new Conversion(
				Money.of("80", "UAH"), Money.of("2", "USD"), new BigDecimal("0.025")));
		when(transactionRepository.save(any())).thenAnswer(inv -> withId(inv.getArgument(0)));

		TransactionView view = service.transfer(command(USD, new BigDecimal("80")));

		assertThat(bobUsd.getBalance()).isEqualTo(Money.of("2", "USD"));
		assertThat(view.exchangeRate()).isEqualByComparingTo("0.025");
	}

	@Test
	void insufficientFundsLeavesNothingPersisted() {
		givenUsersAndAccounts(bobUah);
		when(currencyConverter.convert(any(), eq(UAH))).thenAnswer(inv -> {
			Money m = inv.getArgument(0);
			return new Conversion(m, m, null);
		});

		BigDecimal tooMuch = new BigDecimal("100.01");
		assertThatThrownBy(() -> service.transfer(command(UAH, tooMuch)))
				.isInstanceOf(InsufficientFundsException.class);
		verify(transactionRepository, never()).save(any());
		assertThat(bobUah.getBalance()).isEqualTo(Money.zero(UAH));
	}

	@Test
	void blockedSenderIsRejected() {
		when(userService.getActiveUser("alice"))
				.thenThrow(new ForbiddenOperationException("blocked"));

		assertThatThrownBy(() -> service.transfer(command(UAH, BigDecimal.ONE)))
				.isInstanceOf(ForbiddenOperationException.class);
	}

	@Test
	void blockedRecipientIsRejected() {
		when(userService.getActiveUser("alice")).thenReturn(alice);
		bob.changeStatus(UserStatus.BLOCKED);
		when(userService.getByUsername("bob")).thenReturn(bob);

		assertThatThrownBy(() -> service.transfer(command(UAH, BigDecimal.ONE)))
				.isInstanceOf(BusinessRuleException.class)
				.hasMessageContaining("blocked");
	}

	private static TransferCommand command(Currency toCurrency, BigDecimal amount) {
		return new TransferCommand("alice", UAH, "bob", toCurrency, amount, null);
	}

	private void givenUsersAndAccounts(Account recipientAccount) {
		when(userService.getActiveUser("alice")).thenReturn(alice);
		when(userService.getByUsername("bob")).thenReturn(bob);
		when(accountService.getFor(alice, UAH)).thenReturn(aliceUah);
		when(accountService.getFor(bob, recipientAccount.getCurrency()))
				.thenReturn(recipientAccount);
	}

	/** Mimics the repository, which assigns an id on save. */
	private static FinancialTransaction withId(FinancialTransaction tx) {
		ReflectionTestUtils.setField(tx, "id", SAVED_TX_ID);
		return tx;
	}

	private static User user(long id, String name) {
		User user = new User(name, "hash", Role.USER, NOW);
		ReflectionTestUtils.setField(user, "id", id);
		return user;
	}

	private static Account account(long id, User owner, Currency currency, String balance) {
		Account account = new Account(owner, currency, NOW);
		ReflectionTestUtils.setField(account, "id", id);
		Money initial = Money.of(new BigDecimal(balance), currency);
		if (initial.isPositive()) {
			account.credit(initial);
		}
		return account;
	}

	@Test
	void transferToOwnAccountInAnotherCurrencyIsAuditedAsExchange() {
		Account aliceUsd = account(11L, alice, USD, "0");
		when(userService.getActiveUser("alice")).thenReturn(alice);
		when(userService.getByUsername("alice")).thenReturn(alice);
		when(accountService.getFor(alice, UAH)).thenReturn(aliceUah);
		when(accountService.getFor(alice, USD)).thenReturn(aliceUsd);
		when(currencyConverter.convert(Money.of("40", "UAH"), USD)).thenReturn(new Conversion(
				Money.of("40", "UAH"), Money.of("1", "USD"), new BigDecimal("0.025")));
		when(transactionRepository.save(any())).thenAnswer(inv -> withId(inv.getArgument(0)));

		TransactionView view = service.transfer(
				new TransferCommand("alice", UAH, "alice", USD, new BigDecimal("40"), null));

		assertThat(view.type()).isEqualTo(TransactionType.EXCHANGE);
		ArgumentCaptor<AuditEntry.Builder> audit =
				ArgumentCaptor.forClass(AuditEntry.Builder.class);
		verify(auditService).record(audit.capture());
		AuditEntry entry = audit.getValue().at(NOW).build();
		assertThat(entry.getAction()).isEqualTo(AuditAction.EXCHANGE);
		assertThat(entry.getDetails()).isEqualTo("40.00 UAH -> alice 1.00 USD @ 0.025");
	}

	@Test
	void transferToTheSameAccountIsRejected() {
		when(userService.getActiveUser("alice")).thenReturn(alice);
		when(userService.getByUsername("alice")).thenReturn(alice);
		when(accountService.getFor(alice, UAH)).thenReturn(aliceUah);

		assertThatThrownBy(() -> service.transfer(
				new TransferCommand("alice", UAH, "alice", UAH, BigDecimal.ONE, null)))
				.isInstanceOf(BusinessRuleException.class);
		assertThat(aliceUah.getBalance()).isEqualTo(Money.of("100", "UAH"));
	}
}
