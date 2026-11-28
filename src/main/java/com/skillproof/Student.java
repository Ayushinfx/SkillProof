package com.skillproof;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import java.util.*;

@Entity
public class Student {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @NotBlank private String name;
    @NotBlank private String college;
    @Email @NotBlank @Column(unique = true) private String email;
    private String bio = "Building useful things and learning in public.";
    @OneToMany(mappedBy = "student", cascade = CascadeType.ALL, orphanRemoval = true) private List<Evidence> evidence = new ArrayList<>();
    public Student() {}
    public Student(String name, String college, String email) { this.name=name; this.college=college; this.email=email.toLowerCase(); }
    public Long getId(){return id;} public String getName(){return name;} public void setName(String v){name=v;}
    public String getCollege(){return college;} public void setCollege(String v){college=v;}
    public String getEmail(){return email;} public void setEmail(String v){email=v==null?null:v.toLowerCase().trim();}
    public String getBio(){return bio;} public void setBio(String v){bio=v;}
    public List<Evidence> getEvidence(){return evidence;}
}
