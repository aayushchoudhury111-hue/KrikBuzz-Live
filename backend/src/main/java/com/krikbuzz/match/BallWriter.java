package com.krikbuzz.match;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

@Component
public class BallWriter {
    @PersistenceContext
    private EntityManager entityManager;

    /** Insert a new ball in the caller's transaction without a merge lookup. */
    public void insert(BallEntity ball) {
        entityManager.persist(ball);
    }
}
