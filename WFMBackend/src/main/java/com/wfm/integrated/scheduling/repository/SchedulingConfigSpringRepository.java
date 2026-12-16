package com.wfm.integrated.scheduling.repository;

import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import org.springframework.data.jpa.repository.JpaRepository;

interface SchedulingConfigSpringRepository extends JpaRepository<SchedulingConfigDocument, String> {}
