package edu.network.bank.account;

/** GIVEN. Should become 404 (Task 3). */
public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException(String id) {
        super("account '" + id + "' does not exist");
    }
}
