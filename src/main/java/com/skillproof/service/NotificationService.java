package com.skillproof.service;

import com.skillproof.domain.Account;
import com.skillproof.domain.Notification;
import com.skillproof.repo.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** In-app messages. Kept intentionally small: no email, no external service. */
@Service
public class NotificationService {

    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional
    public void notify(Account account, String message, String link, String tone) {
        if (account == null) return;
        notifications.save(new Notification(account, message, link, tone));
    }

    @Transactional(readOnly = true)
    public List<Notification> latestFor(Account account) {
        return notifications.findTop20ByAccountOrderByCreatedAtDesc(account);
    }

    @Transactional(readOnly = true)
    public long unseenCount(Account account) {
        return notifications.countByAccountAndSeenFalse(account);
    }

    /** Marks everything this account can see as read. */
    @Transactional
    public void markAllSeen(Account account) {
        List<Notification> unread = notifications.findTop20ByAccountOrderByCreatedAtDesc(account);
        unread.stream().filter(n -> !n.isSeen()).forEach(Notification::markSeen);
        notifications.saveAll(unread);
    }
}
