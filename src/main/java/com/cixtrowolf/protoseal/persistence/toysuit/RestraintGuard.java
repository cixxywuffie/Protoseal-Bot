package com.cixtrowolf.protoseal.persistence.toysuit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "restraint_guards")
public class RestraintGuard {
    @Id
    @Column(length = 65)
    private String id;

    protected RestraintGuard() {}

    public RestraintGuard(String id) {
        this.id = id;
    }
}
