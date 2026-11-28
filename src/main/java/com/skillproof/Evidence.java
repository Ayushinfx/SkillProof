package com.skillproof;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.*;

@Entity
public class Evidence {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) private Student student;
    private String skill; private String title; private String kind; @Column(length=1000) private String url;
    @Enumerated(EnumType.STRING) private Tier tier=Tier.SELF;
    private int complexity=1; private LocalDate completedOn=LocalDate.now(); private boolean completed=true;
    @OneToMany(mappedBy="evidence",cascade=CascadeType.ALL,orphanRemoval=true) private List<Endorsement> endorsements=new ArrayList<>();
    public Long getId(){return id;} public Student getStudent(){return student;} public void setStudent(Student v){student=v;}
    public String getSkill(){return skill;} public void setSkill(String v){skill=v==null?null:v.trim().toLowerCase();}
    public String getTitle(){return title;} public void setTitle(String v){title=v;}
    public String getKind(){return kind;} public void setKind(String v){kind=v;}
    public String getUrl(){return url;} public void setUrl(String v){url=v;}
    public Tier getTier(){return tier;} public void setTier(Tier v){tier=v;}
    public int getComplexity(){return complexity;} public void setComplexity(int v){complexity=v;}
    public LocalDate getCompletedOn(){return completedOn;} public void setCompletedOn(LocalDate v){completedOn=v;}
    public boolean isCompleted(){return completed;} public void setCompleted(boolean v){completed=v;}
    public List<Endorsement> getEndorsements(){return endorsements;}
}
