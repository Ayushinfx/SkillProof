package com.skillproof;

import jakarta.persistence.*;

@Entity
@Table(uniqueConstraints=@UniqueConstraint(columnNames={"evidence_id","endorserEmail"}))
public class Endorsement {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(optional=false) private Evidence evidence;
    private String endorserName; private String endorserEmail; private String endorserCollege;
    @Enumerated(EnumType.STRING) private Role role=Role.STUDENT;
    @Column(length=500) private String comment;
    public Endorsement(){}
    public Endorsement(Evidence e,String name,String email,String college,Role role,String comment){evidence=e;endorserName=name;endorserEmail=email.toLowerCase().trim();endorserCollege=college;this.role=role;this.comment=comment;}
    public String getEndorserName(){return endorserName;} public String getEndorserEmail(){return endorserEmail;}
    public String getEndorserCollege(){return endorserCollege;} public Role getRole(){return role;} public String getComment(){return comment;}
}
