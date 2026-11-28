package com.skillproof;

import org.springframework.stereotype.Service;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.*;

@Service
public class ScoringService {
    public static final String RULES_VERSION="1.0";
    public record Line(Evidence evidence,double weight,int complexity,double recency,double endorsementBonus,double contribution){}
    public record SkillScore(String skill,int score,String confidence,List<Line> lines){}
    public record Ranked(Student student,SkillScore score){}
    private final EvidenceRepository evidenceRepo;
    public ScoringService(EvidenceRepository e){evidenceRepo=e;}
    public List<SkillScore> scoresFor(Student st){return st.getEvidence().stream().filter(Evidence::isCompleted).collect(Collectors.groupingBy(Evidence::getSkill)).entrySet().stream().map(x->score(st,x.getKey(),x.getValue())).sorted(Comparator.comparingInt(SkillScore::score).reversed()).toList();}
    public List<Ranked> rank(String skill){String key=skill.trim().toLowerCase();return evidenceRepo.findBySkill(key).stream().filter(Evidence::isCompleted).collect(Collectors.groupingBy(Evidence::getStudent)).entrySet().stream().map(x->new Ranked(x.getKey(),score(x.getKey(),key,x.getValue()))).sorted(Comparator.comparingInt((Ranked x)->x.score().score()).reversed()).toList();}
    SkillScore score(Student st,String skill,List<Evidence> items){List<Line> lines=items.stream().map(e->{double bonus=endorsementBonus(st,e);double rec=recency(e.getCompletedOn());double contribution=e.getTier().weight*e.getComplexity()*rec+bonus;return new Line(e,e.getTier().weight,e.getComplexity(),rec,bonus,contribution);}).sorted(Comparator.comparingDouble(Line::contribution).reversed()).toList();double raw=0,factor=1;for(Line l:lines){raw+=l.contribution()*factor;factor*=.7;}int score=(int)Math.round(100*(1-Math.exp(-raw/15)));return new SkillScore(skill,score,confidence(items),lines);}
    private double recency(LocalDate d){long months=Math.max(0,ChronoUnit.MONTHS.between(d,LocalDate.now()));return Math.max(.5,Math.exp(-months/36.0));}
    private double endorsementBonus(Student st,Evidence e){double sum=0;for(Endorsement en:e.getEndorsements()){if(en.getEndorserEmail().equalsIgnoreCase(st.getEmail()))continue;double value=switch(en.getRole()){case STUDENT->.5;case VERIFIER->1.0;case ADMIN->1.5;};if(en.getEndorserCollege()!=null&&en.getEndorserCollege().equalsIgnoreCase(st.getCollege()))value*=.5;sum+=value;}return Math.min(3,sum);}
    private String confidence(List<Evidence> items){long verified=items.stream().filter(e->e.getTier().isVerified()).count();boolean serious=items.stream().anyMatch(e->e.getTier().isVerified()&&e.getComplexity()>=3);if(verified>=2&&serious)return "High";if(verified>=1||items.stream().filter(e->!e.getEndorsements().isEmpty()).count()>=2)return "Medium";return "Low";}
    public String nextStep(SkillScore s){return switch(s.confidence()){case "High"->"Strong evidence. Keep your work recent.";case "Medium"->"Add verified work with complexity 3+ to reach high confidence.";default->"Get one piece of evidence verified to increase confidence.";};}
}
