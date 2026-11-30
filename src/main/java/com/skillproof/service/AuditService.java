package com.skillproof.service;

import com.skillproof.domain.AuditLog;
import com.skillproof.repo.AuditLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Append-only trail of security relevant actions. Nothing here ever updates or
 * deletes a row, which is the property that makes the trail worth having.
 */
@Service
public class AuditService {

    public static final String VERIFICATION_DECIDED = "VERIFICATION_DECIDED";
    public static final String VERIFICATION_SUBMITTED = "VERIFICATION_SUBMITTED";
    public static final String ROLE_CHANGED = "ROLE_CHANGED";
    public static final String ACCOUNT_SUSPENDED = "ACCOUNT_SUSPENDED";
    public static final String ACCOUNT_RESTORED = "ACCOUNT_RESTORED";
    public static final String SCOPE_GRANTED = "SCOPE_GRANTED";
    public static final String SCOPE_REVOKED = "SCOPE_REVOKED";
    public static final String REPORT_RAISED = "REPORT_RAISED";
    public static final String REPORT_RESOLVED = "REPORT_RESOLVED";
    public static final String ACCOUNT_CREATED = "ACCOUNT_CREATED";

    private final AuditLogRepository logs;

    public AuditService(AuditLogRepository logs) {
        this.logs = logs;
    }

    @Transactional
    public void record(String actor, String action, String detail) {
        logs.save(new AuditLog(actor == null ? "system" : actor, action, truncate(detail)));
    }

    @Transactional(readOnly = true)
    public List<AuditLog> recent() {
        return logs.findTop100ByOrderByOccurredAtDesc();
    }

    private static String truncate(String detail) {
        if (detail == null) return "";
        return detail.length() <= 600 ? detail : detail.substring(0, 597) + "...";
    }
}
