package com.erp.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Paging and free-text search parameters shared by every list endpoint. */
public record PageQuery(String q, Integer page, Integer size) {
    private static final int MAX_SIZE = 200;

    public Pageable pageable(Sort sort) {
        int p = page == null ? 0 : Math.max(0, page);
        int s = size == null ? 20 : Math.clamp(size, 1, MAX_SIZE);
        return PageRequest.of(p, s, sort);
    }

    public Pageable newestFirst() {
        return pageable(Sort.by(Sort.Direction.DESC, "id"));
    }

    /** A lower-case LIKE pattern in which the user's own wildcards are literal (escape character '\'). */
    public String like() {
        if (q == null || q.isBlank()) return "%";
        String s = q.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + s + "%";
    }
}
