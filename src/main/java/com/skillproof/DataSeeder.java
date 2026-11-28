package com.skillproof;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDate;

@Component
class DataSeeder implements CommandLineRunner {
    private final StudentRepository students; private final EvidenceRepository evidence; private final AccountRepository accounts; private final PasswordEncoder passwords;
    DataSeeder(StudentRepository s,EvidenceRepository e,AccountRepository a,PasswordEncoder p){students=s;evidence=e;accounts=a;passwords=p;}
    @Override public void run(String...args){
        if(students.count()==0){String[][] data={{"Ananya Rao","RVCE Bengaluru","ananya"},{"Karthik S","PES University","karthik"},{"Meera Nair","NITK Surathkal","meera"},{"Arjun Menon","BMS College of Engineering","arjun"},{"Isha Kulkarni","IIIT Bengaluru","isha"},{"Rohan Das","Christ University","rohan"},{"Diya Shah","MS Ramaiah Institute","diya"},{"Vikram Patel","PES University","vikram"},{"Sara Joseph","RVCE Bengaluru","sara"},{"Neel Gupta","NITK Surathkal","neel"}};
            for(int i=0;i<data.length;i++){Student s=students.save(new Student(data[i][0],data[i][1],data[i][2]+"@demo.skillproof.dev"));add(s,"java","Student project API","Project","https://github.com/topics/java",i%3==0?Tier.AUTO:(i%3==1?Tier.ISSUER:Tier.ENDORSED),3+i%3,i+1);add(s,"react","Portfolio and campus project","Project","https://github.com/topics/react",i%2==0?Tier.AUTO:Tier.ISSUER,2+i%4,i+2);add(s,"python","Data challenge submission","Hackathon","https://github.com/topics/python",i%3==0?Tier.ISSUER:Tier.ENDORSED,3,i+3);}
            var all=evidence.findAll();
            for(int i=0;i<all.size();i++){Evidence ev=all.get(i);Role role=i%4==0?Role.VERIFIER:Role.STUDENT;String college=i%2==0?"Independent reviewer":"Open Source Club";Endorsement en=new Endorsement(ev,"Demo reviewer "+(i+1),"reviewer"+i+"@demo.skillproof.dev",college,role,"Reviewed the linked work and confirmed the contribution.");ev.getEndorsements().add(en);if(ev.getTier()==Tier.SELF)ev.setTier(Tier.ENDORSED);evidence.save(ev);}
        }
        students.findAll().forEach(s->{if(!accounts.existsByEmailIgnoreCase(s.getEmail()))accounts.save(new Account(s.getEmail(),passwords.encode("skillproof123"),Role.STUDENT,s));});
        if(!accounts.existsByEmailIgnoreCase("verifier@skillproof.dev"))accounts.save(new Account("verifier@skillproof.dev",passwords.encode("verify123"),Role.VERIFIER,null));
        if(!accounts.existsByEmailIgnoreCase("admin@skillproof.dev"))accounts.save(new Account("admin@skillproof.dev",passwords.encode("admin123"),Role.ADMIN,null));
    }
    private void add(Student s,String skill,String title,String kind,String url,Tier tier,int complexity,int monthsAgo){Evidence e=new Evidence();e.setStudent(s);e.setSkill(skill);e.setTitle(title);e.setKind(kind);e.setUrl(url);e.setTier(tier);e.setComplexity(complexity);e.setCompletedOn(LocalDate.now().minusMonths(monthsAgo));evidence.save(e);}
}
