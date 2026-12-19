package com.navan.travel.model;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** Application-assigned id. Persistable makes save() INSERT directly instead of SELECT-then-merge. */
@MappedSuperclass
public abstract class AssignedIdEntity implements Persistable<String> {

    @Id
    @Column(updatable = false)
    private String id;

    @Transient
    private boolean persisted;

    protected AssignedIdEntity() {
    }

    protected AssignedIdEntity(String prefix) {
        this.id = prefix + UUID.randomUUID();
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return !persisted;
    }

    @PostLoad
    @PostPersist
    void markPersisted() {
        persisted = true;
    }
}
