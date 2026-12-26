package com.trisikol.trisikol_backend.auth;

import org.springframework.data.jpa.repository.JpaRepository;
public interface AccountSecurityEventRepository extends JpaRepository<AccountSecurityEvent, Long> {
    java.util.List<AccountSecurityEvent> findTop50ByTargetIdOrderByIdDesc(Long targetId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select e from AccountSecurityEvent e where e.actorId = :actor and e.requestKey = :key")
    java.util.Optional<AccountSecurityEvent> lockRequest(@org.springframework.data.repository.query.Param("actor") Long actor,
        @org.springframework.data.repository.query.Param("key") String key);
}
