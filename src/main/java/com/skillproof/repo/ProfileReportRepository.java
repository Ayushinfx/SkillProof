package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.ProfileReport;
import com.skillproof.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProfileReportRepository extends JpaRepository<ProfileReport, Long> {

    List<ProfileReport> findByStateOrderByCreatedAtDesc(ProfileReport.State state);

    boolean existsBySubjectAndReporterAndState(Student subject, Account reporter,
                                               ProfileReport.State state);

    long countByState(ProfileReport.State state);
}
