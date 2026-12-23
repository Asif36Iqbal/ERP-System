package com.erp.common;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Entity loading helpers that turn a missing row into a 404. */
@Component
@RequiredArgsConstructor
public class Db {
    private final EntityManager em;

    public <T> T get(Class<T> type, Long id) {
        T found = id == null ? null : em.find(type, id);
        if (found == null) throw new NotFoundException(label(type), id);
        return found;
    }

    /** Like {@link #get} but null-safe, for optional references. */
    public <T> T getOptional(Class<T> type, Long id) {
        return id == null ? null : get(type, id);
    }

    /**
     * Loads the current row and locks it until the transaction ends, so that concurrent
     * status changes and stock movements on the same record run one after the other.
     */
    public <T> T lock(Class<T> type, Long id) {
        T found = get(type, id);
        em.flush();
        em.refresh(found, LockModeType.PESSIMISTIC_WRITE);
        return found;
    }

    public <T> T save(T entity) {
        em.persist(entity);
        return entity;
    }

    public void delete(Object entity) {
        em.remove(entity);
        em.flush();
    }

    private static String label(Class<?> type) {
        String spaced = type.getSimpleName().replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase();
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
