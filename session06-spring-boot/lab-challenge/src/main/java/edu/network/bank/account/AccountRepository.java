package edu.network.bank.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** GIVEN. findById, findAll, save ... come from JpaRepository. */
public interface AccountRepository extends JpaRepository<Account, String> {

    List<Account> findAllByOrderByIdAsc();
}
