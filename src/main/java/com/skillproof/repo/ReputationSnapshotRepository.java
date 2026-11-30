package com.skillproof.repo;

import com.skillproof.domain.ReputationSnapshot;
import com.skillproof.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReputationSnapshotRepository extends JpaRepository<ReputationSnapshot, Long> {

    Optional<ReputationSnapshot> findByStudentAndCapturedOn(Student student, LocalDate capturedOn);

    List<ReputationSnapshot> findByStudentOrderByCapturedOnAsc(Student student);
}
