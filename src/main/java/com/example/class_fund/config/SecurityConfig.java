package com.example.class_fund.config;

import com.example.class_fund.member.repository.MemberRepository;
import com.example.class_fund.security.MemberStateFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, MemberRepository members) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/login", "/invite/**", "/css/**", "/js/**", "/error").permitAll()
                        // Any logged-in member can see the members list (GET /members) and add someone (POST /members).
                        // Everything about one specific member (/members/{id}/...) is admin only.
                        .requestMatchers("/members/*/**").hasRole("ADMIN")
                        // Viewing contributions is for any logged-in member. Changing them is admin only,
                        // and the services also check the admin can actually see that contribution.
                        .requestMatchers("/contributions/new").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/contributions", "/contributions/*/settings", "/contributions/*/close").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/contributions/*/payments/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                // Re-check status and role against the database on every request.
                .addFilterBefore(new MemberStateFilter(members), AuthorizationFilter.class)
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/", true)
                        .permitAll())
                .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
                // invite tokens live in URLs, so never leak them through the Referer header
                .headers(headers -> headers.referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER)));
        return http.build();
    }
}