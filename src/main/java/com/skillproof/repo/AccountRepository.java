package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    Optional<Account> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<Account> findByRoleOrderByCreatedAtDesc(Role role);

    long countByRole(Role role);

    @Query("""
           select a from Account a
           left join a.student s
           where lower(a.email) like lower(concat('%', :q, '%'))
              or lower(coalesce(s.name, a.displayName, '')) like lower(concat('%', :q, '%'))
           order by a.createdAt desc
           """)
    List<Account> search(@Param("q") String q);
}
