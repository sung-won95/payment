package com.study.payment.infrastructure;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "test_entity")
public class TestEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    protected TestEntity() {
    }

    private TestEntity(String name) {
        this.name = name;
    }

    public static TestEntity create(String name) {
        return new TestEntity(name);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
