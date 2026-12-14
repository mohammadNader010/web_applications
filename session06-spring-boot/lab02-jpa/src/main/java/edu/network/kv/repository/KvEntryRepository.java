package edu.network.kv.repository;

import edu.network.kv.entity.KvEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * An interface, no class. Spring Data writes the implementation at startup:
 * save, findById, findAll, deleteById, count, existsById ... come from JpaRepository.
 *
 * Derived query: the method NAME is parsed into JPQL
 *   findBy KeyStartingWith OrderBy KeyAsc
 *   -> select e from KvEntry e where e.key like ?1% order by e.key asc
 */
public interface KvEntryRepository extends JpaRepository<KvEntry, String> {

    List<KvEntry> findByKeyStartingWithOrderByKeyAsc(String prefix);
}
