package com.skillproof.repo;

import com.skillproof.domain.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {

    Optional<Student> findByEmailIgnoreCase(String email);

    Optional<Student> findBySlug(String slug);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsBySlug(String slug);

    /** Distinct colleges, for the discover filter. */
    @Query("select distinct s.college from Student s where s.college is not null order by s.college")
    List<String> findColleges();

    /** Distinct departments, for the discover filter. */
    @Query("""
           select distinct s.department from Student s
           where s.department is not null and s.department <> ''
           order by s.department
           """)
    List<String> findDepartments();

    /**
     * Search and filter in one query. Every parameter is a non-null string and
     * an empty string means "no constraint", which keeps the generated SQL free
     * of untyped null comparisons.
     */
    @Query("""
           select distinct s from Student s
           left join s.skills sk
           where (:q = ''
                  or lower(s.name) like lower(concat('%', :q, '%'))
                  or lower(s.college) like lower(concat('%', :q, '%'))
                  or lower(sk.name) like lower(concat('%', :q, '%')))
             and (:college = '' or s.college = :college)
             and (:department = '' or coalesce(s.department, '') = :department)
           """)
    List<Student> search(@Param("q") String q,
                         @Param("college") String college,
                         @Param("department") String department);
}
