package edu.network.bank.account;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * GIVEN. Read-only:
 *   GET /accounts        all accounts, sorted by id
 *   GET /accounts/{id}   one account, or 404 (after Task 3)
 * There is no endpoint to create accounts: insert them in the database (README, Step 0).
 */
@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountRepository repository;

    public AccountController(AccountRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<AccountResponse> all() {
        return repository.findAllByOrderByIdAsc().stream().map(AccountResponse::from).toList();
    }

    @GetMapping("/{id}")
    public AccountResponse one(@PathVariable String id) {
        return repository.findById(id).map(AccountResponse::from)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }
}
