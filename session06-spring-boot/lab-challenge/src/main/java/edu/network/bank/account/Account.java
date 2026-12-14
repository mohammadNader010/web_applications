package edu.network.bank.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * GIVEN. One row of table bank_account. Hibernate creates the table (ddl-auto=update);
 * YOU insert the rows (the accounts) before running TransferCheck: see README, Step 0.
 *
 *   id       varchar(20)  primary key      'ACC-01'
 *   owner    varchar(64)                   'ahmad'
 *   balance  bigint                        1000
 *   version  bigint                        0      (@Version: optimistic locking, Lab 03)
 */
@Entity
@Table(name = "bank_account")
public class Account {

    @Id
    @Column(length = 20)
    private String id;

    @Column(nullable = false, length = 64)
    private String owner;

    @Column(nullable = false)
    private long balance;

    @Version
    private Long version;

    protected Account() {
    }

    public Account(String id, String owner, long balance) {
        this.id = id;
        this.owner = owner;
        this.balance = balance;
    }

    /** Takes money out. Never below 0. Do not change this method. */
    public void withdraw(long amount) {
        if (amount > balance) {
            throw new InsufficientFundsException(id, balance, amount);
        }
        balance = balance - amount;
    }

    /** Puts money in. Do not change this method. */
    public void deposit(long amount) {
        balance = balance + amount;
    }

    public String getId() { return id; }
    public String getOwner() { return owner; }
    public long getBalance() { return balance; }
}
