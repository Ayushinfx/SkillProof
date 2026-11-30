package com.skillproof.repo;

import com.skillproof.domain.Evidence;
import com.skillproof.domain.Skill;
import com.skillproof.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface EvidenceRepository extends JpaRepository<Evidence, Long> {

    List<Evidence> findBySkillOrderByCompletedOnDesc(Skill skill);

    List<Evidence> findByStudentOrderByCreatedAtDesc(Student student);

    long countByStudent(Student student);

    /** Duplicate guard: the same link may not be filed twice under one skill. */
    boolean existsBySkillAndUrlIgnoreCase(Skill skill, String url);

    @Query("select count(e) from Evidence e where e.storedFile is not null")
    long countWithFiles();
}
