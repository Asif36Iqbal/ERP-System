package com.erp.admin;

import com.erp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Records who did what. Entries are written in the caller's transaction, so they exist only if the action does. */
@Service
@RequiredArgsConstructor
public class AuditService {
    private final JdbcClient jdbc;

    public void log(String action, String entity, String reference, String details) {
        logAs(CurrentUser.name(), action, entity, reference, details);
    }

    public void log(String action, String entity, String reference) {
        log(action, entity, reference, null);
    }

    public void logAs(String username, String action, String entity, String reference, String details) {
        jdbc.sql("insert into audit_log (username, action, entity, reference, details) values (?, ?, ?, left(?, 120), left(?, 500))")
                .params(username, action, entity, reference, details).update();
    }
}
