package edu.network.bank;

import edu.network.bank.account.Account;
import edu.network.bank.account.AccountRepository;
import edu.network.bank.account.InsufficientFundsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The intentionally broken variant exists only in tests, against its own database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:rollback-demo;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.h2.console.enabled=false"
})
@Import(RollbackDemonstrationTest.ProbeConfiguration.class)
class RollbackDemonstrationTest {
    @Autowired AccountRepository accounts;
    @Autowired RollbackProbe probe;

    @BeforeEach
    void seedBeforeExperiment() {
        accounts.deleteAll();
        accounts.saveAllAndFlush(List.of(new Account("ACC-01", "ahmad", 1000),
                new Account("ACC-02", "sara", 1000), new Account("ACC-03", "ali", 1000)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void depositThenFailedWithdrawalShowsWhyOneTransactionIsNecessary(boolean transactional) {
        assertThatThrownBy(() -> {
            if (transactional) probe.withTransaction();
            else probe.withoutTransaction();
        }).isInstanceOf(InsufficientFundsException.class);

        assertThat(accounts.findById("ACC-01").orElseThrow().getBalance()).isEqualTo(1000);
        long destination = accounts.findById("ACC-02").orElseThrow().getBalance();
        assertThat(destination).isEqualTo(transactional ? 1000 : 2001);
        System.out.printf("Rollback experiment %s @Transactional: source=1000, destination=%d%n",
                transactional ? "with" : "without", destination);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfiguration {
        @Bean
        RollbackProbe rollbackProbe(AccountRepository accounts) {
            return new RollbackProbe(accounts);
        }
    }

    static class RollbackProbe {
        private final AccountRepository accounts;

        RollbackProbe(AccountRepository accounts) {
            this.accounts = accounts;
        }

        @Transactional
        public void withTransaction() {
            depositThenWithdraw();
        }

        public void withoutTransaction() {
            depositThenWithdraw();
        }

        private void depositThenWithdraw() {
            Account to = accounts.findById("ACC-02").orElseThrow();
            to.deposit(1001);
            // Force SQL to run: a flush is still undone by the outer transaction's rollback.
            // Without an outer transaction, this repository call commits the deposit by itself.
            accounts.saveAndFlush(to);
            Account from = accounts.findById("ACC-01").orElseThrow();
            from.withdraw(1001); // Must throw; never swallow the failure and continue.
            accounts.saveAndFlush(from);
        }
    }
}
