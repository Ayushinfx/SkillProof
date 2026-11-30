package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.SkillCategory;
import com.skillproof.domain.VerifierAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerifierAssignmentRepository extends JpaRepository<VerifierAssignment, Long> {

    List<VerifierAssignment> findByVerifier(Account verifier);

    boolean existsByVerifierAndCategory(Account verifier, SkillCategory category);

    void deleteByVerifierAndCategory(Account verifier, SkillCategory category);

    void deleteByVerifier(Account verifier);
}
