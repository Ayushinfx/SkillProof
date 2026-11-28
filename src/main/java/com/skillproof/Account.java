package com.skillproof;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import java.util.*;

@Entity
@Table(name="accounts")
public class Account {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(unique=true,nullable=false) @Email private String email;
    @Column(nullable=false) private String password;
    @Enumerated(EnumType.STRING) @Column(nullable=false) private Role role=Role.STUDENT;
    @OneToOne private Student student;
    public Account(){}
    public Account(String email,String password,Role role,Student student){this.email=email.toLowerCase().trim();this.password=password;this.role=role;this.student=student;}
    public Long getId(){return id;} public String getEmail(){return email;} public String getPassword(){return password;} public Role getRole(){return role;} public Student getStudent(){return student;}
}
