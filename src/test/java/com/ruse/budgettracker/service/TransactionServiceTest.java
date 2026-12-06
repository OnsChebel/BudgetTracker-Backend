package com.ruse.budgettracker.service;

import com.ruse.budgettracker.model.Account;
import com.ruse.budgettracker.model.Category;
import com.ruse.budgettracker.model.Transaction;
import com.ruse.budgettracker.model.User;
import com.ruse.budgettracker.repository.AccountRepository;
import com.ruse.budgettracker.repository.CategoryRepository;
import com.ruse.budgettracker.repository.TransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionServiceTest {

    private TransactionRepository transactionRepository;
    private AccountRepository accountRepository;
    private CategoryRepository categoryRepository;
    private TransactionService service;

    private User user;
    private Account account;
    private Category category;

    @BeforeEach
    void setUp() {
        transactionRepository = mock(TransactionRepository.class);
        accountRepository = mock(AccountRepository.class);
        categoryRepository = mock(CategoryRepository.class);
        service = new TransactionService(transactionRepository, accountRepository, categoryRepository);

        user = userWithId(1L);

        account = new Account();
        account.setId(10L);
        account.setUser(user);

        category = new Category();
        category.setId(20L);
        category.setUser(user);

        when(accountRepository.findById(10L)).thenReturn(Optional.of(account));
        when(categoryRepository.findById(20L)).thenReturn(Optional.of(category));
        when(transactionRepository.save(any(Transaction.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ---------- outils ----------

    private User userWithId(Long id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    private Transaction validTransaction() {
        Transaction t = new Transaction();
        t.setAmount(50.0);
        t.setTransactionDate(LocalDate.of(2026, 12, 5));
        t.setType("EXPENSE");
        Account a = new Account();
        a.setId(10L);
        t.setAccount(a);
        Category c = new Category();
        c.setId(20L);
        t.setCategory(c);
        return t;
    }

    private void assertRejected(Transaction t, int expectedStatus) {
        assertThatThrownBy(() -> service.createTransaction(t, user))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(expectedStatus));
        verify(transactionRepository, never()).save(any(Transaction.class));
    }

    // ---------- chemin nominal (BB-22 / CP-12) ----------

    @Test
    @DisplayName("BB-22 / CP-12 - transaction valide, type 'income' normalisé en INCOME")
    void validTransaction_isSaved_andTypeIsNormalized() {
        Transaction t = validTransaction();
        t.setType("income");

        Transaction saved = service.createTransaction(t, user);

        assertThat(saved.getType()).isEqualTo("INCOME");
        assertThat(saved.getAccount()).isSameAs(account);
        assertThat(saved.getCategory()).isSameAs(category);
        verify(transactionRepository).save(t);
    }

    // ---------- montant (BB-13, BB-14 / CP-13) ----------

    @ParameterizedTest(name = "montant = {0} -> 400")
    @NullSource
    @ValueSource(doubles = {0.0, -5.0})
    @DisplayName("BB-13 / BB-14 / CP-13 - montant absent, nul ou négatif")
    void invalidAmount_isRejected(Double amount) {
        Transaction t = validTransaction();
        t.setAmount(amount);
        assertRejected(t, 400);
    }

    // ---------- date (BB-15 / CP-13) ----------

    @Test
    @DisplayName("BB-15 / CP-13 - date absente")
    void missingDate_isRejected() {
        Transaction t = validTransaction();
        t.setTransactionDate(null);
        assertRejected(t, 400);
    }

    // ---------- type (BB-16, BB-17 / CP-14) ----------

    @ParameterizedTest(name = "type = {0} -> 400")
    @NullSource
    @ValueSource(strings = {"TRANSFER", ""})
    @DisplayName("BB-16 / BB-17 / CP-14 - type absent ou invalide")
    void invalidType_isRejected(String type) {
        Transaction t = validTransaction();
        t.setType(type);
        assertRejected(t, 400);
    }

    // ---------- compte et catégorie obligatoires (BB-18 / CP-14) ----------

    @Test
    @DisplayName("BB-18 / CP-14 - compte absent")
    void missingAccount_isRejected() {
        Transaction t = validTransaction();
        t.setAccount(null);
        assertRejected(t, 400);
    }

    @Test
    @DisplayName("CP-14 - catégorie absente")
    void missingCategory_isRejected() {
        Transaction t = validTransaction();
        t.setCategory(null);
        assertRejected(t, 400);
    }

    // ---------- existence (BB-19 / CP-15) ----------

    @Test
    @DisplayName("BB-19 / CP-15 - compte introuvable -> 404")
    void unknownAccount_isNotFound() {
        when(accountRepository.findById(10L)).thenReturn(Optional.empty());
        assertRejected(validTransaction(), 404);
    }

    @Test
    @DisplayName("CP-15 - catégorie introuvable -> 404")
    void unknownCategory_isNotFound() {
        when(categoryRepository.findById(20L)).thenReturn(Optional.empty());
        assertRejected(validTransaction(), 404);
    }

    // ---------- appartenance (BB-20, BB-21 / CP-15) ----------

    @Test
    @DisplayName("BB-20 / CP-15 - compte d'un autre utilisateur -> 403")
    void accountOfAnotherUser_isForbidden() {
        account.setUser(userWithId(2L));
        assertRejected(validTransaction(), 403);
    }

    @Test
    @DisplayName("BB-21 / CP-15 - catégorie d'un autre utilisateur -> 403")
    void categoryOfAnotherUser_isForbidden() {
        category.setUser(userWithId(2L));
        assertRejected(validTransaction(), 403);
    }

    @Test
    @DisplayName("CP-14 - compte présent mais sans identifiant")
    void accountWithoutId_isRejected() {
        Transaction t = validTransaction();
        t.getAccount().setId(null);
        assertRejected(t, 400);
    }

    @Test
    @DisplayName("CP-14 - catégorie présente mais sans identifiant")
    void categoryWithoutId_isRejected() {
        Transaction t = validTransaction();
        t.getCategory().setId(null);
        assertRejected(t, 400);
    }
}