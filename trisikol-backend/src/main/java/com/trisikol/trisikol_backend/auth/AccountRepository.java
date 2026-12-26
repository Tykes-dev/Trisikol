package com.trisikol.trisikol_backend.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByMobile(String mobile);
    Optional<Account> findByVerifiedEmail(String email);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from Account a where a.mobile = :mobile")
    Optional<Account> lockByMobile(@org.springframework.data.repository.query.Param("mobile") String mobile);
    boolean existsByRole(Account.Role role);
    @org.springframework.data.jpa.repository.Query("select count(a) from Account a where a.id = :id and a.credentialVersion = :revision and a.passwordChangeRequired = false")
    long operationalCredentialMatches(@org.springframework.data.repository.query.Param("id") Long id,
        @org.springframework.data.repository.query.Param("revision") long revision);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from Account a where a.id = :id")
    Optional<Account> lockById(@org.springframework.data.repository.query.Param("id") Long id);
    @org.springframework.data.jpa.repository.Query("select a from Account a where a.role in :roles and (locate(lower(:search), lower(a.name)) > 0 or locate(:search, a.mobile) > 0) order by a.id desc")
    org.springframework.data.domain.Page<Account> searchManaged(@org.springframework.data.repository.query.Param("roles") java.util.List<Account.Role> roles,
        @org.springframework.data.repository.query.Param("search") String search, org.springframework.data.domain.Pageable pageable);
    java.util.List<Account> findByRoleOrderByIdAsc(Account.Role role);
}
