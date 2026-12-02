package com.example.class_fund.audit.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Writes one row to audit_log for every action that changes money, access or membership.
 * It joins the caller's transaction, so an action and its audit row are saved together or not at all.
 * Never put secrets (passwords, invite tokens) in the details.
 */
@Service
@Transactional
public class AuditService {

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * @param details alternating key and value pairs, for example {@code "amount", amount, "method", "CASH"}
     */
    public void log(Long actorId, String action, String entityType, Long entityId, Object... details) {
        if (details.length % 2 != 0) {
            throw new IllegalArgumentException("Audit details must be key and value pairs.");
        }
        entityManager.createNativeQuery("""
                        insert into audit_log (actor_id, action, entity_type, entity_id, details)
                        values (:actorId, :action, :entityType, :entityId, cast(:details as jsonb))
                        """)
                .setParameter("actorId", actorId)
                .setParameter("action", action)
                .setParameter("entityType", entityType)
                .setParameter("entityId", entityId)
                .setParameter("details", toJson(details))
                .executeUpdate();
    }

    private static String toJson(Object[] pairs) {
        StringBuilder json = new StringBuilder("{");
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) json.append(',');
            json.append('"').append(escape(String.valueOf(pairs[i]))).append("\":");
            Object value = pairs[i + 1];
            if (value == null) {
                json.append("null");
            } else if (value instanceof BigDecimal decimal) {
                json.append(decimal.toPlainString());
            } else if (value instanceof Number || value instanceof Boolean) {
                json.append(value);
            } else {
                json.append('"').append(escape(value.toString())).append('"');
            }
        }
        return json.append('}').toString();
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}