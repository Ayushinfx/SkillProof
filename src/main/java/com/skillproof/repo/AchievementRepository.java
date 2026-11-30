package com.skillproof.repo;

import com.skillproof.domain.Achievement;
import com.skillproof.domain.AchievementType;
import com.skillproof.domain.Student;
import com.skillproof.domain.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AchievementRepository extends JpaRepository<Achievement, Long> {

    List<Achievement> findByStudentOrderByEndDateDesc(Student student);

    List<Achievement> findByStudentAndTypeOrderByEndDateDesc(Student student, AchievementType type);

    boolean existsByStudentAndTypeAndTitleIgnoreCase(Student student, AchievementType type, String title);

    long countByStatus(VerificationStatus status);

    @Query("""
           select a.type, count(a)
           from Achievement a
           where a.status = com.skillproof.domain.VerificationStatus.VERIFIED
           group by a.type
           """)
    List<Object[]> verifiedCountByType();
}
