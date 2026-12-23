package com.erp.admin;

import com.erp.common.*;
import com.erp.security.Permission;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static com.erp.common.BusinessException.check;

@Service
@RequiredArgsConstructor
@Transactional
public class AdminService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Db db;

    public record RoleRef(Long id, String name) {
    }

    public record UserView(Long id, String username, String fullName, String email, boolean enabled, List<RoleRef> roles) {
        static UserView of(AppUser u) {
            return new UserView(u.getId(), u.getUsername(), u.getFullName(), u.getEmail(), u.isEnabled(),
                    u.getRoles().stream().map(r -> new RoleRef(r.getId(), r.getName()))
                            .sorted(Comparator.comparing(RoleRef::name)).toList());
        }
    }

    public record UserInput(
            @NotBlank @Size(max = 60) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "use letters, digits, dot, dash and underscore") String username,
            @NotBlank @Size(max = 120) String fullName,
            @Email @Size(max = 160) String email,
            boolean enabled,
            @Size(min = 8, max = 72) String password,
            @NotEmpty Set<Long> roleIds) {
    }

    public record RoleView(Long id, String name, String description, Set<Permission> permissions) {
        static RoleView of(Role r) {
            return new RoleView(r.getId(), r.getName(), r.getDescription(), new TreeSet<>(r.getPermissions()));
        }
    }

    public record RoleInput(@NotBlank @Size(max = 60) String name, @Size(max = 255) String description,
                            @NotEmpty Set<Permission> permissions) {
    }

    @Transactional(readOnly = true)
    public PageResult<UserView> searchUsers(PageQuery query) {
        return PageResult.of(users.search(query.like(), query.pageable(Sort.by("username"))), UserView::of);
    }

    public UserView saveUser(Long id, UserInput in) {
        AppUser u = id == null ? new AppUser() : db.lock(AppUser.class, id);
        if (id == null) check(in.password() != null, "A new user needs a password");
        u.setUsername(in.username().toLowerCase());
        u.setFullName(in.fullName());
        u.setEmail(in.email());
        u.setEnabled(in.enabled());
        u.setRoles(new HashSet<>(in.roleIds().stream().map(r -> db.get(Role.class, r)).toList()));
        if (in.password() != null) {
            u.setPasswordHash(encoder.encode(in.password()));
            u.setLockedUntil(null);
            u.setFailedAttempts(0);
        }
        users.saveAndFlush(u);
        requireAdmin();
        if (id != null && (in.password() != null || !in.enabled())) {
            jdbc.sql("delete from refresh_token where user_id = ?").param(id).update();
        }
        audit.log(id == null ? "CREATE" : "UPDATE", "User", u.getUsername());
        return UserView.of(u);
    }

    @Transactional(readOnly = true)
    public List<RoleView> listRoles() {
        return roles.findAll(Sort.by("name")).stream().map(RoleView::of).toList();
    }

    public RoleView saveRole(Long id, RoleInput in) {
        Role r = id == null ? new Role() : db.lock(Role.class, id);
        r.setName(in.name());
        r.setDescription(in.description());
        r.getPermissions().clear();
        r.getPermissions().addAll(in.permissions());
        roles.saveAndFlush(r);
        requireAdmin();
        audit.log(id == null ? "CREATE" : "UPDATE", "Role", r.getName());
        return RoleView.of(r);
    }

    public void deleteRole(Long id) {
        Role r = db.get(Role.class, id);
        db.delete(r);
        audit.log("DELETE", "Role", r.getName());
    }

    /** Nobody may lock the whole company out of administration. */
    private void requireAdmin() {
        check(users.countActiveAdmins() > 0, "At least one enabled user must keep the ADMIN permission");
    }
}
