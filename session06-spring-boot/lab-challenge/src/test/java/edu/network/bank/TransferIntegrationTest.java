package edu.network.bank;

import edu.network.bank.account.Account;
import edu.network.bank.account.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:transfer-tests;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.h2.console.enabled=false"
})
class TransferIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;
    @Autowired AccountRepository accounts;
    @Autowired PlatformTransactionManager transactionManager;

    @BeforeEach
    void seed(org.junit.jupiter.api.TestInfo test) {
        jdbc.update("delete from bank_account");
        long destinationBalance = test.getTestMethod().orElseThrow().getName()
                .equals("overflowingDepositRollsBackWithdrawal") ? Long.MAX_VALUE : 1000;
        jdbc.update("insert into bank_account(id, owner, balance, version) values "
                + "('ACC-01','ahmad',1000,0),('ACC-02','sara',?,0),('ACC-03','ali',1000,0)",
                destinationBalance);
    }

    ResponseEntity<Map> post(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return http.exchange("/transfers", HttpMethod.POST, new HttpEntity<>(json, headers), Map.class);
    }

    long balance(String id) {
        return jdbc.queryForObject("select balance from bank_account where id=?", Long.class, id);
    }

    void problem(ResponseEntity<Map> response, int status) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody()).containsEntry("status", status).containsKeys("detail", "title");
    }

    @Test
    void transferReturnsCreatedAndPersistsBothRows() {
        var response = post("{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":100}");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).containsAllEntriesOf(Map.of(
                "from", "ACC-01", "to", "ACC-02", "fromBalance", 900, "toBalance", 1100, "amount", 100));
        assertThat(balance("ACC-01")).isEqualTo(900);
        assertThat(balance("ACC-02")).isEqualTo(1100);
        assertThat(balance("ACC-03")).isEqualTo(1000);
        assertThat(http.getForEntity("/accounts", List.class).getBody()).hasSize(3);
        assertThat(http.getForEntity("/accounts/ACC-01", Map.class).getBody()).containsEntry("balance", 900);
    }

    @Test
    void invalidRequestsAre400AndNeverChangeBalances() {
        for (String json : List.of("{}", "{\"from\":\" \",\"to\":\"ACC-02\",\"amount\":1}",
                "{\"from\":\"ACC-01\",\"amount\":1}",
                "{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":0}",
                "{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":-1}",
                "{\"from\":\"ACC-01\",\"to\":\"ACC-01\",\"amount\":1}", "not-json")) {
            problem(post(json), 400);
        }
        assertThat(balance("ACC-01")).isEqualTo(1000);
        assertThat(balance("ACC-02")).isEqualTo(1000);
    }

    @Test
    void missingAccountDoesNotChangeBalances() {
        problem(post("{\"from\":\"ACC-01\",\"to\":\"missing\",\"amount\":100}"), 404);
        problem(post("{\"from\":\"missing\",\"to\":\"ACC-02\",\"amount\":100}"), 404);
        problem(http.getForEntity("/accounts/missing", Map.class), 404);
        assertThat(balance("ACC-01")).isEqualTo(1000);
        assertThat(balance("ACC-02")).isEqualTo(1000);
    }

    @Test
    void insufficientFundsAre409AndFullBalanceCanBeTransferred() {
        problem(post("{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":1001}"), 409);
        assertThat(balance("ACC-01")).isEqualTo(1000);
        assertThat(balance("ACC-02")).isEqualTo(1000);
        assertThat(post("{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":1000}").getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(balance("ACC-01")).isZero();
        assertThat(balance("ACC-02")).isEqualTo(2000);
    }

    @Test
    void overflowingDepositRollsBackWithdrawal() {
        problem(post("{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":1}"), 400);
        assertThat(balance("ACC-01")).isEqualTo(1000);
        assertThat(balance("ACC-02")).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void hundredConcurrentHttpTransfersPreserveMoneyAndExactlyMatchSuccessfulResponses() throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(100)) {
            List<Future<ResponseEntity<Map>>> futures = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                futures.add(pool.submit(() -> {
                    assertThat(start.await(15, TimeUnit.SECONDS)).isTrue();
                    return post("{\"from\":\"ACC-01\",\"to\":\"ACC-02\",\"amount\":1}");
                }));
            }
            start.countDown();
            int success = 0;
            for (var future : futures) {
                var response = future.get(30, TimeUnit.SECONDS);
                if (response.getStatusCode() == HttpStatus.CREATED) success++;
                else problem(response, 409);
            }
            assertThat(success).isPositive();
            assertThat(balance("ACC-01")).isEqualTo(1000 - success);
            assertThat(balance("ACC-02")).isEqualTo(1000 + success);
            assertThat(balance("ACC-03")).isEqualTo(1000);
            System.out.printf("100 concurrent HTTP transfers: %d created, %d conflicts, total balance 3000%n",
                    success, 100 - success);
        }
    }

    @Test
    void versionConflictDeterministicallyRollsBackBothRows() throws Exception {
        var read = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> transfer = () -> {
                try {
                    new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        Account from = accounts.findById("ACC-01").orElseThrow();
                        Account to = accounts.findById("ACC-02").orElseThrow();
                        try { read.await(10, TimeUnit.SECONDS); }
                        catch (Exception e) { throw new IllegalStateException(e); }
                        from.withdraw(100);
                        to.deposit(100);
                    });
                    return true;
                } catch (ConcurrencyFailureException e) {
                    return false;
                }
            };
            var first = pool.submit(transfer);
            var second = pool.submit(transfer);
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(balance("ACC-01")).isEqualTo(900);
            assertThat(balance("ACC-02")).isEqualTo(1100);
        }
    }
}
