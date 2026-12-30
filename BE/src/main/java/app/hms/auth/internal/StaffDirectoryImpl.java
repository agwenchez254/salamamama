package app.hms.auth.internal;

import app.hms.auth.StaffDirectory;
import app.hms.shared.security.Role;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class StaffDirectoryImpl implements StaffDirectory {
    private final UserRepository users;

    StaffDirectoryImpl(UserRepository users) { this.users = users; }

    @Override
    @Transactional(readOnly = true)
    public Optional<Staff> clinician(UUID userId) {
        return users.findById(userId).filter(UserAccount::isEnabled)
                .flatMap(u -> u.getRoles().stream().filter(Role::isClinical).findFirst()
                        .map(r -> new Staff(u.getId(), u.getFullName(), r, u.getFacilityId())));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Staff> byIds(Collection<UUID> ids) {
        Map<UUID, Staff> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (UserAccount u : users.findAllById(ids)) {
            Role role = u.getRoles().stream().filter(Role::isClinical).findFirst().or(() -> u.getRoles().stream().findFirst()).orElse(null);
            out.put(u.getId(), new Staff(u.getId(), u.getFullName(), role, u.getFacilityId()));
        }
        return out;
    }
}
