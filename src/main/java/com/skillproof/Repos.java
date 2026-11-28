package com.skillproof;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

interface StudentRepository extends JpaRepository<Student,Long>{ Optional<Student> findByEmailIgnoreCase(String email); boolean existsByEmailIgnoreCase(String email); }
interface EvidenceRepository extends JpaRepository<Evidence,Long>{ List<Evidence> findBySkill(String skill); }
interface AccountRepository extends JpaRepository<Account,Long>{ Optional<Account> findByEmailIgnoreCase(String email); boolean existsByEmailIgnoreCase(String email); }
