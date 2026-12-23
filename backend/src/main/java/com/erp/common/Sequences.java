package com.erp.common;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gapless document numbers: the counter row stays locked until the caller's transaction ends. */
@Component
@RequiredArgsConstructor
public class Sequences {
    private final JdbcClient jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public String next(String prefix) {
        long value = jdbc.sql("""
                insert into document_sequence (prefix, last_value) values (?, 1)
                on conflict (prefix) do update set last_value = document_sequence.last_value + 1
                returning last_value""").param(prefix).query(Long.class).single();
        return "%s-%06d".formatted(prefix, value);
    }
}
