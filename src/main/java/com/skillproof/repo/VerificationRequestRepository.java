package com.skillproof.repo;

import com.skillproof.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface VerificationRequestRepository extends JpaRepository<VerificationRequest, Long> {

    List<VerificationRequest> findByStudentOrderBySubmittedAtDesc(Student student);

    long countByStatus(VerificationStatus status);

    /** An open request already exists for this skill. */
    Optional<VerificationRequest> findFirstBySkillAndStatus(Skill skill, VerificationStatus status);

    Optional<VerificationRequest> findFirstByAchievementAndStatus(Achievement achievement,
                                                                 VerificationStatus status);

    /** The queue a verifier may act on: open requests inside their scope. */
    @Query("""
           select r from VerificationRequest r
           where r.status = com.skillproof.domain.VerificationStatus.PENDING
             and r.category in :categories
           order by r.submittedAt asc
           """)
    List<VerificationRequest> openInScope(@Param("categories") Collection<SkillCategory> categories);

    /** Every open request, for administrators, who have unrestricted scope. */
    List<VerificationRequest> findByStatusOrderBySubmittedAtAsc(VerificationStatus status);

    @Query("""
           select r from VerificationRequest r
           where r.closedBy = :reviewer
           order by r.closedAt desc
           """)
    List<VerificationRequest> closedBy(@Param("reviewer") Account reviewer);

    @Query("""
           select count(r) from VerificationRequest r
           where r.status = com.skillproof.domain.VerificationStatus.PENDING
             and r.category in :categories
           """)
    long countOpenInScope(@Param("categories") Collection<SkillCategory> categories);
}
