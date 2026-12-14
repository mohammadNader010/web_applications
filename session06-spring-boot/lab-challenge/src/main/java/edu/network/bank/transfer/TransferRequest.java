package edu.network.bank.transfer;

/**
 * Body of POST /transfers:  {"from":"ACC-01","to":"ACC-02","amount":100}
 *
 * TODO (Task 1): add validation. from and to must not be blank, amount must be greater than 0.
 *                A missing or invalid field -> 400 (ApiErrorHandler already handles @Valid failures).
 */
public record TransferRequest(String from, String to, long amount) {
}
