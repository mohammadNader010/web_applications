package edu.network.bank.transfer;

import edu.network.bank.account.AccountRepository;
import org.springframework.stereotype.Service;


@Service
public class TransferService {

    private final AccountRepository accounts;

    public TransferService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public TransferResponse transfer(String fromId, String toId, long amount) {
        // TODO
        throw new UnsupportedOperationException("Task 2");
    }
}
