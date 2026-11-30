package com.skillproof.config;

import com.skillproof.domain.Account;
import com.skillproof.domain.Role;
import com.skillproof.repo.AccountRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;

import java.util.List;

/**
 * Authentication, and the coarse URL layer of authorisation.
 *
 * <p>These rules are the outer gate only. Every action that depends on who owns
 * a record is checked again in the service layer, because a URL rule cannot
 * express "the student who owns this skill". Both layers have to agree before
 * anything is written.
 *
 * <p>CSRF protection is left on, and the H2 console is deliberately not
 * exposed, so there is no path that bypasses the application to edit a
 * verification status directly.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Loads an account and maps it onto a Spring Security principal. A
     * suspended account is marked disabled, so suspension takes effect at the
     * next login attempt and at the next session check.
     */
    @Bean
    public UserDetailsService userDetailsService(AccountRepository accounts) {
        return email -> {
            Account account = accounts.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new UsernameNotFoundException("No account for " + email));
            return User.withUsername(account.getEmail())
                    .password(account.getPassword())
                    .authorities(List.of(new SimpleGrantedAuthority(account.getRole().authority())))
                    .disabled(!account.isActive())
                    .build();
        };
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                // Public surface: landing page, auth pages, static assets,
                // public profiles, discovery and leaderboards.
                .requestMatchers(
                        "/", "/login", "/register", "/error", "/denied",
                        "/how-it-works", "/scoring",
                        "/css/**", "/js/**", "/img/**", "/favicon.ico")
                    .permitAll()
                .requestMatchers("/p/**", "/discover", "/leaderboard").permitAll()

                // Reviewing is restricted to verifiers and administrators.
                .requestMatchers("/verify/**").hasAnyRole(Role.VERIFIER.name(), Role.ADMIN.name())

                // Platform administration.
                .requestMatchers("/admin/**").hasRole(Role.ADMIN.name())

                // Everything else requires a signed-in account.
                .anyRequest().authenticated())

            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .defaultSuccessUrl("/dashboard", true)
                .failureUrl("/login?error")
                .permitAll())

            .logout(logout -> logout
                .logoutRequestMatcher(new AntPathRequestMatcher("/logout", "POST"))
                .logoutSuccessUrl("/?signedOut")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"))

            .exceptionHandling(ex -> ex.accessDeniedPage("/denied"))

            .headers(headers -> headers
                .frameOptions(frame -> frame.deny())
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; "
                        + "img-src 'self' data: https:; "
                        + "style-src 'self' 'unsafe-inline'; "
                        + "script-src 'self'; "
                        + "form-action 'self'; "
                        + "frame-ancestors 'none'; "
                        + "base-uri 'self'")))

            .csrf(Customizer.withDefaults());

        return http.build();
    }
}
