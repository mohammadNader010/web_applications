package edu.network.bank.account;

/** GIVEN. JSON:  {"id":"ACC-01","owner":"ahmad","balance":1000} */
public record AccountResponse(String id, String owner, long balance) {
    public static AccountResponse from(Account a) {
        return new AccountResponse(a.getId(), a.getOwner(), a.getBalance());
    }
}
