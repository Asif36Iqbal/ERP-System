package com.erp.setup;

import com.erp.admin.*;
import com.erp.common.ErpProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

/** Creates the first administrator, and the sample data when that is switched on. */
@Slf4j
@Component
@RequiredArgsConstructor
public class Bootstrap implements ApplicationRunner {
    private final UserRepository users;
    private final AdminService admin;
    private final DemoData demo;
    private final ErpProperties props;

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) return;
        String password = props.adminPassword();
        if (password == null || password.isBlank()) {
            if (props.demoData()) {
                password = DemoData.PASSWORD;
            } else {
                byte[] bytes = new byte[12];
                new SecureRandom().nextBytes(bytes);
                password = Base64.getUrlEncoder().encodeToString(bytes);
                log.warn("Created user 'admin' with password '{}'. Sign in and change it.", password);
            }
        }
        if (password.length() < 8) throw new IllegalStateException("ERP_ADMIN_PASSWORD must have at least 8 characters");
        Long role = admin.listRoles().stream().filter(r -> r.name().equals("Administrator")).findFirst().orElseThrow().id();
        admin.saveUser(null, new AdminService.UserInput("admin", "Administrator", null, true, password, Set.of(role)));
        if (props.demoData()) demo.load();
    }
}
