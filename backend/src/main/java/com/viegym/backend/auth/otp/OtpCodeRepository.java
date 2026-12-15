package com.viegym.backend.auth.otp;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {
    /** Khóa dòng challenge: hai lần verify đồng thời chỉ một lần thành công, số lần sai không bị mất. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OtpCode o where o.id = :id")
    Optional<OtpCode> findForUpdate(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OtpCode o where o.resetProofHash = :proofHash")
    Optional<OtpCode> findByResetProofForUpdate(String proofHash);

    /** Challenge REGISTER còn dùng được gắn với mật khẩu hiện có của user (không mang mật khẩu riêng). */
    @Query("""
        select o from OtpCode o
        where o.userId = :userId and o.purpose = com.viegym.backend.auth.otp.OtpPurpose.REGISTER
          and o.pendingPasswordHash is null and o.consumedAt is null and o.expiresAt > :now
          and o.attemptCount < o.maxAttempts
        order by o.createdAt desc limit 1
        """)
    Optional<OtpCode> findReusableLoginChallenge(UUID userId, Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update OtpCode o set o.resetProofConsumedAt = :now
        where o.userId = :userId and o.resetProofHash is not null and o.resetProofConsumedAt is null
        """)
    int consumeAllResetProofs(UUID userId, Instant now);

    /** Vô hiệu các challenge khác cùng purpose của user (sau khi một challenge thành công). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update OtpCode o set o.consumedAt = :now
        where o.userId = :userId and o.purpose = :purpose and o.consumedAt is null and o.id <> :keepId
        """)
    int consumeOthers(UUID userId, OtpPurpose purpose, UUID keepId, Instant now);
}
