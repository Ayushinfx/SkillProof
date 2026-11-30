package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findTop20ByAccountOrderByCreatedAtDesc(Account account);

    long countByAccountAndSeenFalse(Account account);
}
