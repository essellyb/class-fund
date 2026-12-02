package com.example.class_fund.config;


import com.example.class_fund.domain.enums.Role;
import com.example.class_fund.member.repository.MemberRepository;
import com.example.class_fund.member.service.MemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates the first admin from environment variables, only when no admin exists yet. */
@Component
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);

    private final MemberRepository members;
    private final MemberService memberService;
    private final String name;
    private final String phone;
    private final String email;
    private final String password;

    public AdminSeeder(MemberRepository members,
                       MemberService memberService,
                       @Value("${app.admin.name:}") String name,
                       @Value("${app.admin.phone:}") String phone,
                       @Value("${app.admin.email:}") String email,
                       @Value("${app.admin.password:}") String password) {
        this.members = members;
        this.memberService = memberService;
        this.name = name;
        this.phone = phone;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (members.existsByRole(Role.ADMIN)) return;

            if (name.isBlank() || phone.isBlank() || password.isBlank()) {
                log.warn("No admin exists. Set ADMIN_NAME, ADMIN_PHONE and ADMIN_PASSWORD to create the first one.");
                return;
            }
            if (password.length() < MemberService.MIN_PASSWORD_LENGTH) {
                log.error("ADMIN_PASSWORD must be at least {} characters. No admin was created.", MemberService.MIN_PASSWORD_LENGTH);
                return;
            }
            memberService.createAdmin(name, phone, email, password);
            log.info("First admin '{}' created. You can remove ADMIN_PASSWORD from your environment now.", name);
        } catch (RuntimeException e) {
            log.error("Admin seeding failed: {}", e.getMessage());
        }
    }
}