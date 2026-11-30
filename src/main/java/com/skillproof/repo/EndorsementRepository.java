package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.Endorsement;
import com.skillproof.domain.Skill;
import com.skillproof.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EndorsementRepository extends JpaRepository<Endorsement, Long> {

    boolean existsBySkillAndEndorser(Skill skill, Account endorser);

    List<Endorsement> findBySkillOrderByCreatedAtDesc(Skill skill);

    /** Endorsements received across all of a student's skills. */
    @Query("""
           select e from Endorsement e
           where e.skill.student = :student
           order by e.createdAt desc
           """)
    List<Endorsement> findForStudent(@Param("student") Student student);

    /** Endorsements this account has given, used to show its own history. */
    List<Endorsement> findByEndorserOrderByCreatedAtDesc(Account endorser);

    long countByEndorser(Account endorser);
}
