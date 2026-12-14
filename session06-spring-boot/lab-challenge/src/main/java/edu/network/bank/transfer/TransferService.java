package edu.network.bank.transfer;

import edu.network.bank.account.Account;
import edu.network.bank.account.AccountNotFoundException;
import edu.network.bank.account.AccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {
    private final AccountRepository accounts;

    private final boolean pessimisticLocking;

    public TransferService(AccountRepository accounts,
                           @Value("${bank.transfer.pessimistic-locking:false}") boolean pessimisticLocking) {
        this.accounts = accounts;
        this.pessimisticLocking = pessimisticLocking;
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
        // Acquire both accounts in the same ID order, even for opposite-direction transfers.
        String firstId = fromId.compareTo(toId) < 0 ? fromId : toId;
        String secondId = firstId.equals(fromId) ? toId : fromId;
        Account first = load(firstId);
        Account second = load(secondId);
        Account from = firstId.equals(fromId) ? first : second;
        Account to = firstId.equals(toId) ? first : second;
        from.withdraw(amount);
        // Account.deposit is supplied unchanged; guard its long arithmetic here.
        if (to.getBalance() > Long.MAX_VALUE - amount) {
            throw new IllegalArgumentException("destination balance would overflow");
        }
        to.deposit(amount);
        // Hibernate dirty checking writes both rows at commit; no separate save transactions.
        return new TransferResponse(fromId, from.getBalance(), toId, to.getBalance(), amount);
    }

    private Account load(String id) {
        return (pessimisticLocking ? accounts.findLockedById(id) : accounts.findById(id))
                .orElseThrow(() -> new AccountNotFoundException(id));
    }
}
