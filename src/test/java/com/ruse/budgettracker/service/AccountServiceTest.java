package com.ruse.budgettracker.service;

import com.ruse.budgettracker.dto.AccountBalance;
import com.ruse.budgettracker.model.Account;
import com.ruse.budgettracker.repository.AccountRepository;
import com.ruse.budgettracker.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AccountServiceTest {

    private AccountRepository accountRepository;
    private TransactionRepository transactionRepository;
    private AccountService accountService;

    @BeforeEach
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        transactionRepository = mock(TransactionRepository.class);
        accountService = new AccountService(accountRepository, transactionRepository);
    }

    @Test
    @DisplayName("CP-10 / BB-25 - solde total : 0.1 + 0.2 - 0 = 0.30 (BCK-04)")
    void totalBalance_isRoundedToTwoDecimals() {
        // solde initial 0.1, revenus 0.2, dépenses 0
        when(accountRepository.getTotalBalanceByUserId(1L)).thenReturn(0.1);
        when(transactionRepository.getTotalIncomeByUserId(1L)).thenReturn(0.2);
        when(transactionRepository.getTotalExpenseByUserId(1L)).thenReturn(0.0);

        Double total = accountService.getTotalBalanceByUserId(1L);

        // Échec prévu : le code renvoie 0.30000000000000004
        assertThat(total).isEqualTo(0.30);
    }

    @Test
    @DisplayName("CP-11 - soldes par compte : même calcul, arrondi à 2 décimales")
    void balancesPerAccount_areRounded() {
        Account account = new Account();
        account.setId(1L);
        account.setName("Courant");
        account.setCurrency("TND");
        account.setInitialBalance(0.1);

        when(accountRepository.findByUserId(1L)).thenReturn(List.of(account));
        when(transactionRepository.sumByAccountAndType(1L))
                .thenReturn(List.<Object[]>of(new Object[]{1L, "INCOME", 0.2}));

        List<AccountBalance> balances = accountService.getBalances(1L);

        assertThat(balances).hasSize(1);
        assertThat(balances.get(0).balance()).isEqualTo(0.30);
    }
}