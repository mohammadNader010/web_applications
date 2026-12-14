package edu.network.bank;

import edu.network.bank.account.Account;
import edu.network.bank.account.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:bonus-tests;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.jpa.hibernate.ddl-auto=create-drop", "spring.h2.console.enabled=false"
})
@ActiveProfiles("bonus")
class BonusTransferIntegrationTest {
    @Autowired TestRestTemplate http;
    @Autowired AccountRepository accounts;

    @BeforeEach
    void seedBeforeRequests() {
        accounts.deleteAll();
        accounts.saveAllAndFlush(List.of(new Account("ACC-01", "ahmad", 1000),
                new Account("ACC-02", "sara", 1000), new Account("ACC-03", "ali", 1000)));
    }

    @Test
    void thirtyTransfersAllReturnCreated() throws Exception {
        concurrentTransfers(false);
    }

    @Test
    void thirtyOppositeDirectionTransfersAllReturnCreatedWithoutDeadlock() throws Exception {
        concurrentTransfers(true);
    }

    void concurrentTransfers(boolean oppositeDirections) throws Exception {
        var start = new CountDownLatch(1);
        int netDebit = 0;
        try (var pool = Executors.newFixedThreadPool(30)) {
            List<Future<ResponseEntity<Map>>> responses = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                boolean reverse = oppositeDirections && i % 2 == 1;
                netDebit += reverse ? -1 : 1;
                String from = reverse ? "ACC-02" : "ACC-01";
                String to = reverse ? "ACC-01" : "ACC-02";
                responses.add(pool.submit(() -> {
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    return http.postForEntity("/transfers", Map.of("from", from, "to", to, "amount", 1), Map.class);
                }));
            }
            start.countDown();
            for (var future : responses) {
                var response = future.get(30, TimeUnit.SECONDS);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
                assertThat(((Number) response.getBody().get("fromBalance")).longValue()).isNotNegative();
                assertThat(((Number) response.getBody().get("toBalance")).longValue()).isNotNegative();
            }
        }
        assertThat(accounts.findById("ACC-01").orElseThrow().getBalance()).isEqualTo(1000 - netDebit);
        assertThat(accounts.findById("ACC-02").orElseThrow().getBalance()).isEqualTo(1000 + netDebit);
        assertThat(accounts.findById("ACC-03").orElseThrow().getBalance()).isEqualTo(1000);
        System.out.printf("Bonus %s: 30 created, 0 conflicts, total balance 3000%n",
                oppositeDirections ? "opposite directions" : "same direction");
    }
}
