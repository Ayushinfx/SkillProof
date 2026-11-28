package com.skillproof;

import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import java.util.*;

@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
    @Bean UserDetailsService userDetailsService(AccountRepository accounts){return email->{Account a=accounts.findByEmailIgnoreCase(email).orElseThrow(()->new UsernameNotFoundException("Account not found"));return new User(a.getEmail(),a.getPassword(),List.of(new SimpleGrantedAuthority("ROLE_"+a.getRole().name())));};}
    @Bean SecurityFilterChain filterChain(HttpSecurity http)throws Exception{
        http.authorizeHttpRequests(a->a.requestMatchers("/","/login","/register","/error","/style.css").permitAll().requestMatchers("/evidence/*/verify").hasAnyRole("VERIFIER","ADMIN").requestMatchers("/students/*/evidence","/evidence/*/endorse","/account/**").authenticated().anyRequest().permitAll())
            .formLogin(f->f.loginPage("/login").defaultSuccessUrl("/",true).permitAll())
            .logout(l->l.logoutSuccessUrl("/"))
            .csrf(c->c.ignoringRequestMatchers("/h2-console/**"))
            .headers(h->h.frameOptions(f->f.sameOrigin()));
        return http.build();
    }
}
