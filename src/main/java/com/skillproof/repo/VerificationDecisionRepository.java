package com.skillproof.repo;

import com.skillproof.domain.Account;
import com.skillproof.domain.VerificationDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VerificationDecisionRepository extends JpaRepository<VerificationDecision, Long> {

    List<VerificationDecision> findByReviewerOrderByDecidedAtDesc(Account reviewer);

    long countByReviewer(Account reviewer);

    List<VerificationDecision> findTop30ByOrderByDecidedAtDesc();
}
