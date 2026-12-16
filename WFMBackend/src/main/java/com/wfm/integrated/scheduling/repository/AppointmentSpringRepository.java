package com.wfm.integrated.scheduling.repository;

import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface AppointmentSpringRepository extends JpaRepository<AppointmentDocument, String> {

    List<AppointmentDocument> findByState(String state, org.springframework.data.domain.Pageable pageable);

    List<AppointmentDocument> findByStateIn(List<String> states, org.springframework.data.domain.Pageable pageable);
}
