package com.viegym.backend.auth.otp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Gửi email ngoài luồng request: thời gian phản hồi không lộ email có tồn tại hay không, và SMTP chậm
 * không giữ giao dịch. Thử tối đa 3 lần; log chỉ có challengeId + loại lỗi, không có mã hay địa chỉ email.
 */
@Component
@EnableAsync
class OtpDelivery {
    private static final Logger log = LoggerFactory.getLogger(OtpDelivery.class);
    private static final long[] RETRY_DELAYS_MS = {2_000, 5_000};

    private final OtpMailer mailer;

    OtpDelivery(OtpMailer mailer) {
        this.mailer = mailer;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRequested(OtpRequested event) {
        for (int attempt = 1; ; attempt++) {
            try {
                mailer.send(event.email(), event.purpose(), event.code(), event.ttl());
                log.info("Đã gửi OTP {} cho challenge {} (lần {})", event.purpose(), event.challengeId(), attempt);
                return;
            } catch (RuntimeException ex) {
                log.warn("Gửi OTP cho challenge {} thất bại lần {}: {}", event.challengeId(), attempt,
                    ex.getClass().getSimpleName());
                if (attempt > RETRY_DELAYS_MS.length) {
                    log.error("Bỏ gửi OTP cho challenge {} sau {} lần", event.challengeId(), attempt);
                    return;
                }
                try {
                    Thread.sleep(RETRY_DELAYS_MS[attempt - 1]);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }
}
