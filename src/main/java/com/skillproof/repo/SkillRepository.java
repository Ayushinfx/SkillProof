package com.skillproof.repo;

import com.skillproof.domain.Skill;
import com.skillproof.domain.SkillCategory;
import com.skillproof.domain.Student;
import com.skillproof.domain.VerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface SkillRepository extends JpaRepository<Skill, Long> {

    List<Skill> findByStudentOrderByNameAsc(Student student);

    Optional<Skill> findByStudentAndNormalisedName(Student student, String normalisedName);

    boolean existsByStudentAndNormalisedName(Student student, String normalisedName);

    long countByStatus(VerificationStatus status);

    /** Verified skills with a given name, used by the per-skill leaderboard. */
    List<Skill> findByNormalisedNameAndStatus(String normalisedName, VerificationStatus status);

    List<Skill> findByCategoryAndStatus(SkillCategory category, VerificationStatus status);

    /** The most common verified skill names, for the leaderboard picker. */
    @Query("""
           select s.normalisedName, count(s)
           from Skill s
           where s.status = com.skillproof.domain.VerificationStatus.VERIFIED
           group by s.normalisedName
           order by count(s) desc, s.normalisedName asc
           """)
    List<Object[]> topVerifiedSkillNames();

    @Query("""
           select s.category, count(s)
           from Skill s
           where s.status = com.skillproof.domain.VerificationStatus.VERIFIED
           group by s.category
           order by count(s) desc
           """)
    List<Object[]> verifiedCountByCategory();
}
