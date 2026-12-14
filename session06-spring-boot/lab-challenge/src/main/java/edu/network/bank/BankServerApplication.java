package edu.network.bank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** The challenge server: accounts and transfers, port 8080. Component scan starts here: edu.network.bank */
@SpringBootApplication
public class BankServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankServerApplication.class, args);
    }
}
