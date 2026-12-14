package edu.network.bank.transfer;

import edu.network.bank.account.Account;
import edu.network.bank.account.AccountNotFoundException;
import edu.network.bank.account.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {
    private final AccountRepository accounts;

    public TransferService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /** Both managed accounts commit together. @Version rejects concurrent stale updates. */
    @Transactional
    public TransferResponse transfer(String fromId, String toId, long amount) {
        if (fromId == null || fromId.isBlank() || toId == null || toId.isBlank()) {
            throw new IllegalArgumentException("from and to must not be blank");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
        if (fromId.equals(toId)) {
            throw new IllegalArgumentException("from and to must be different accounts");
        }
        Account from = accounts.findById(fromId)
                .orElseThrow(() -> new AccountNotFoundException(fromId));
        from.withdraw(amount);
        Account to = accounts.findById(toId)
                .orElseThrow(() -> new AccountNotFoundException(toId));
        // Account.deposit is supplied unchanged; guard its long arithmetic here.
        if (to.getBalance() > Long.MAX_VALUE - amount) {
            throw new IllegalArgumentException("destination balance would overflow");
        }
        to.deposit(amount);
        // Hibernate dirty checking writes both rows at commit; no separate save transactions.
        return new TransferResponse(fromId, from.getBalance(), toId, to.getBalance(), amount);
    }
}
