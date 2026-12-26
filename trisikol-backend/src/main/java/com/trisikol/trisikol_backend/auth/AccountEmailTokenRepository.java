package com.trisikol.trisikol_backend.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;

public interface AccountEmailTokenRepository extends JpaRepository<AccountEmailToken, String> {
    Optional<AccountEmailToken> findByAccountIdAndPurpose(Long accountId, String purpose);
    void deleteByAccountIdAndPurpose(Long accountId, String purpose);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from AccountEmailToken t where t.tokenHash = :hash")
    Optional<AccountEmailToken> lockByHash(@org.springframework.data.repository.query.Param("hash") String hash);
}
