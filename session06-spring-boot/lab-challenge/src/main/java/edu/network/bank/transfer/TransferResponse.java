package edu.network.bank.transfer;

/** GIVEN. Answer of a successful transfer: the new balances of both accounts. */
public record TransferResponse(String from, long fromBalance, String to, long toBalance, long amount) {
}
