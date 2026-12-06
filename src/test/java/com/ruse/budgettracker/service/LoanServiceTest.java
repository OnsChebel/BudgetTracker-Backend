package com.ruse.budgettracker.service;

import com.ruse.budgettracker.dto.LoanScheduleRow;
import com.ruse.budgettracker.model.Loan;
import com.ruse.budgettracker.repository.LoanRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoanServiceTest {

    private LoanRepository repository;
    private LoanService loanService;

    @BeforeEach
    void setUp() {
        repository = mock(LoanRepository.class);
        when(repository.save(any(Loan.class))).thenAnswer(inv -> inv.getArgument(0));
        loanService = new LoanService(repository);
    }

    private Loan loan(Double principal, Double annualInterest, Integer term) {
        Loan loan = new Loan();
        loan.setPrincipal(principal);
        loan.setAnnualInterest(annualInterest);
        loan.setLoanTerm(term);
        return loan;
    }

    private void assertRejected(Loan loan, String expectedReason) {
        assertThatThrownBy(() -> loanService.createLoan(loan))
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(400);
                    assertThat(e.getReason()).isEqualTo(expectedReason);
                });
        verify(repository, never()).save(any(Loan.class));
    }

    // ---------- échéancier (CP-25, BB-10, BB-11) ----------

    @Test
    @DisplayName("CP-25 - échéancier 10000 / 5 % / 12 mois : structure et premier mois")
    void schedule_hasTwelveRows_andCorrectFirstRow() {
        List<LoanScheduleRow> schedule = loanService.generateLoanSchedule(loan(10000.0, 5.0, 12));

        assertThat(schedule).hasSize(12);
        assertThat(schedule.get(0).getMonth()).isEqualTo(1);
        assertThat(schedule.get(11).getMonth()).isEqualTo(12);

        LoanScheduleRow first = schedule.get(0);
        assertThat(first.getInterestPayment()).isCloseTo(41.67, within(0.001));
        assertThat(first.getPrincipalPayment()).isCloseTo(814.40, within(0.001));
        assertThat(first.getTotalPayment()).isCloseTo(856.07, within(0.001));
        assertThat(first.getRemainingBalance()).isCloseTo(9185.60, within(0.001));
    }

    @Test
    @DisplayName("CP-25 / BB-11 - le capital restant dû après la dernière mensualité est ≈ 0 (BCK-07)")
    void schedule_finalBalanceIsZero() {
        List<LoanScheduleRow> schedule = loanService.generateLoanSchedule(loan(10000.0, 5.0, 12));

        double finalBalance = schedule.get(11).getRemainingBalance();

        // Échec prévu : le code donne environ 0.06
        assertThat(finalBalance).isCloseTo(0.0, within(0.05));
    }

    @Test
    @DisplayName("BB-12 - 1000 / 3 % / 6 mois : branche « solde < 0 ramené à 0 »")
    void schedule_negativeBalanceIsClampedToZero() {
        List<LoanScheduleRow> schedule = loanService.generateLoanSchedule(loan(1000.0, 3.0, 6));

        LoanScheduleRow last = schedule.get(5);
        assertThat(last.getTotalPayment()).isCloseTo(168.13, within(0.001));
        assertThat(last.getRemainingBalance()).isEqualTo(0.0);
    }

    // ---------- mensualité (CP-23, BB-08, BB-09) ----------

    @Test
    @DisplayName("CP-23 / BB-08 - mensualité avec taux positif : 10000 / 5 % / 12 = 856.07")
    void monthlyPayment_positiveRate() {
        assertThat(loanService.calculateMonthlyPayment(loan(10000.0, 5.0, 12)))
                .isCloseTo(856.07, within(0.001));
    }

    @Test
    @DisplayName("BB-09 - mensualité avec taux nul : 1000 / 0 % / 3 = 333.33")
    void monthlyPayment_zeroRate() {
        assertThat(loanService.calculateMonthlyPayment(loan(1000.0, 0.0, 3)))
                .isCloseTo(333.33, within(0.001));
    }

    // ---------- création et validation (CP-26, BB-01 à BB-07, BN-05, BN-07) ----------

    @Test
    @DisplayName("BB-01 - création nominale : l'identifiant est remis à null et le prêt est enregistré")
    void createLoan_nominal_resetsId_andSaves() {
        Loan loan = loan(10000.0, 5.0, 12);
        loan.setId(99L);

        Loan saved = loanService.createLoan(loan);

        assertThat(saved.getId()).isNull();
        verify(repository).save(loan);
    }

    @ParameterizedTest(name = "capital = {0} -> 400")
    @NullSource
    @ValueSource(doubles = {0.0, -1.0})
    @DisplayName("BB-02 / BB-03 / CP-26 - capital absent, nul ou négatif")
    void invalidPrincipal_isRejected(Double principal) {
        assertRejected(loan(principal, 5.0, 12), "Principal must be greater than zero");
    }

    @ParameterizedTest(name = "taux = {0} -> 400")
    @NullSource
    @ValueSource(doubles = {-0.01, 100.01})
    @DisplayName("BB-04 / BB-05 / CP-26 - taux absent ou hors de [0 ; 100]")
    void invalidRate_isRejected(Double rate) {
        assertRejected(loan(10000.0, rate, 12), "Annual interest rate must be between 0 and 100");
    }

    @ParameterizedTest(name = "durée = {0} -> 400")
    @NullSource
    @ValueSource(ints = {0, 601})
    @DisplayName("BB-06 / BB-07 / CP-26 - durée absente ou hors de [1 ; 600]")
    void invalidTerm_isRejected(Integer term) {
        assertRejected(loan(10000.0, 5.0, term), "Loan term must be between 1 and 600 months");
    }

    @ParameterizedTest(name = "taux = {0} -> accepté")
    @ValueSource(doubles = {0.0, 100.0})
    @DisplayName("BN-05 - taux aux bornes valides")
    void boundaryRates_areAccepted(double rate) {
        loanService.createLoan(loan(10000.0, rate, 12));
        verify(repository).save(any(Loan.class));
    }

    @ParameterizedTest(name = "durée = {0} -> acceptée")
    @ValueSource(ints = {1, 600})
    @DisplayName("BN-07 - durée aux bornes valides")
    void boundaryTerms_areAccepted(int term) {
        loanService.createLoan(loan(10000.0, 5.0, term));
        verify(repository).save(any(Loan.class));
    }
}