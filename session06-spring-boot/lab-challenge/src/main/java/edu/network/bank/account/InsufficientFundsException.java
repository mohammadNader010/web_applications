package edu.network.bank.account;

/** GIVEN. Thrown by Account.withdraw(). Should become 409 (Task 3). A RuntimeException: rollback. */
public class InsufficientFundsException extends RuntimeException {
    public InsufficientFundsException(String id, long balance, long amount) {
        super("account '" + id + "' has " + balance + ", cannot withdraw " + amount);
    }
}
