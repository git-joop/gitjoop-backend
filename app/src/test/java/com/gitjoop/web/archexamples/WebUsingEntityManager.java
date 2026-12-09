package com.gitjoop.web.archexamples;

import jakarta.persistence.EntityManager;

/** B-4를 일부러 어긴 예시: web이 EntityManager를 직접 쓴다. */
public class WebUsingEntityManager {

    private final EntityManager em;

    public WebUsingEntityManager(EntityManager em) {
        this.em = em;
    }

    public void clear() {
        em.clear();
    }
}
