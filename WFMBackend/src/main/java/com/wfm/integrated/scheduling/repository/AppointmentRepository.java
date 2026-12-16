package com.wfm.integrated.scheduling.repository;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AppointmentRepository {

    private final AppointmentSpringRepository jpa;

    public AppointmentRepository(AppointmentSpringRepository jpa) {
        this.jpa = jpa;
    }

    public AppointmentDocument save(AppointmentDocument doc) {
        if (doc.getId() == null || doc.getId().isBlank()) {
            doc.setId(IdGenerator.newId());
        }
        return jpa.save(doc);
    }

    public Optional<AppointmentDocument> findById(String id) {
        if (!IdGenerator.isValidId(id)) {
            return Optional.empty();
        }
        return jpa.findById(id);
    }

    public List<AppointmentDocument> findByState(String state, int limit) {
        return jpa.findByState(state, PageRequest.of(0, limit));
    }

    public List<AppointmentDocument> findByStates(List<String> states, int limit) {
        return jpa.findByStateIn(states, PageRequest.of(0, limit));
    }

    @Transactional
    public void updateFields(String id, Consumer<AppointmentDocument> updater) {
        if (!IdGenerator.isValidId(id)) {
            return;
        }
        jpa.findById(id).ifPresent(doc -> {
            updater.accept(doc);
            jpa.save(doc);
        });
    }
}
