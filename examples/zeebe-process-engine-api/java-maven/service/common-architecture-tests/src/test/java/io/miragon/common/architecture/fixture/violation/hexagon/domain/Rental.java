package io.miragon.common.architecture.fixture.violation.hexagon.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Breaks the technology-neutral domain: a domain class is a JPA entity. */
@Entity
public class Rental {

    @Id
    private String id;

    public String id() {
        return id;
    }
}
