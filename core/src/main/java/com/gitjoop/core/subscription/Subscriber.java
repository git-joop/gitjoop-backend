package com.gitjoop.core.subscription;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 구독자. 로그인 없음, 이메일로만 구분 (02-architecture.md §4.1).
 * 수신 거부·영구 반송·스팸 신고·일시 반송 3일 연속이면 행 삭제 (DEC-15). 인증 토큰은 해시만 저장.
 */
@Entity
@Table(name = "subscriber")
public class Subscriber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SubscriberStatus status;

    @Column(name = "consented_at", nullable = false)
    private Instant consentedAt;

    @Column(name = "verification_token_hash")
    private String verificationTokenHash;

    @Column(name = "verification_expires_at")
    private Instant verificationExpiresAt;

    @Column(name = "verification_mail_date")
    private LocalDate verificationMailDate;

    @Column(name = "verification_mail_count", nullable = false)
    private int verificationMailCount;

    @Column(name = "unsubscribe_token", nullable = false)
    private String unsubscribeToken;

    @Column(name = "soft_bounce_streak", nullable = false)
    private int softBounceStreak;

    @Column(name = "last_soft_bounce_date")
    private LocalDate lastSoftBounceDate;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Subscriber() {
    }

    public Subscriber(String email, String unsubscribeToken, Instant consentedAt) {
        this.email = email;
        this.unsubscribeToken = unsubscribeToken;
        this.consentedAt = consentedAt;
        this.status = SubscriberStatus.PENDING;
        this.createdAt = consentedAt;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public SubscriberStatus getStatus() {
        return status;
    }

    public void setStatus(SubscriberStatus status) {
        this.status = status;
    }

    public Instant getConsentedAt() {
        return consentedAt;
    }

    public void setConsentedAt(Instant consentedAt) {
        this.consentedAt = consentedAt;
    }

    public String getVerificationTokenHash() {
        return verificationTokenHash;
    }

    public void setVerificationTokenHash(String verificationTokenHash) {
        this.verificationTokenHash = verificationTokenHash;
    }

    public Instant getVerificationExpiresAt() {
        return verificationExpiresAt;
    }

    public void setVerificationExpiresAt(Instant verificationExpiresAt) {
        this.verificationExpiresAt = verificationExpiresAt;
    }

    public LocalDate getVerificationMailDate() {
        return verificationMailDate;
    }

    public void setVerificationMailDate(LocalDate verificationMailDate) {
        this.verificationMailDate = verificationMailDate;
    }

    public int getVerificationMailCount() {
        return verificationMailCount;
    }

    public void setVerificationMailCount(int verificationMailCount) {
        this.verificationMailCount = verificationMailCount;
    }

    public String getUnsubscribeToken() {
        return unsubscribeToken;
    }

    public void setUnsubscribeToken(String unsubscribeToken) {
        this.unsubscribeToken = unsubscribeToken;
    }

    public int getSoftBounceStreak() {
        return softBounceStreak;
    }

    public void setSoftBounceStreak(int softBounceStreak) {
        this.softBounceStreak = softBounceStreak;
    }

    public LocalDate getLastSoftBounceDate() {
        return lastSoftBounceDate;
    }

    public void setLastSoftBounceDate(LocalDate lastSoftBounceDate) {
        this.lastSoftBounceDate = lastSoftBounceDate;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public void setActivatedAt(Instant activatedAt) {
        this.activatedAt = activatedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

}
