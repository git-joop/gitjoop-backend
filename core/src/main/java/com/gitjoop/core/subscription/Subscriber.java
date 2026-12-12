package com.gitjoop.core.subscription;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "subscriber")
public class Subscriber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Column(name = "email", nullable = false)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SubscriberStatus status;

    @Column(name = "consented_at", nullable = false)
    private Instant consentedAt;

    @Column(name = "verification_token_hash")
    private @Nullable String verificationTokenHash;

    @Column(name = "verification_expires_at")
    private @Nullable Instant verificationExpiresAt;

    @Column(name = "verification_mail_date")
    private @Nullable LocalDate verificationMailDate;

    @Column(name = "verification_mail_count", nullable = false)
    private int verificationMailCount;

    @Column(name = "unsubscribe_token", nullable = false)
    private String unsubscribeToken;

    @Column(name = "soft_bounce_streak", nullable = false)
    private int softBounceStreak;

    @Column(name = "last_soft_bounce_date")
    private @Nullable LocalDate lastSoftBounceDate;

    @Column(name = "activated_at")
    private @Nullable Instant activatedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "welcome_run_id")
    private @Nullable Long welcomeRunId;

    protected Subscriber() {}

    public Subscriber(String email, String unsubscribeToken, Instant consentedAt) {
        this.email = email;
        this.unsubscribeToken = unsubscribeToken;
        this.consentedAt = consentedAt;
        this.status = SubscriberStatus.PENDING;
        this.createdAt = consentedAt;
    }

    public @Nullable Long getId() {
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

    public @Nullable String getVerificationTokenHash() {
        return verificationTokenHash;
    }

    public void setVerificationTokenHash(@Nullable String verificationTokenHash) {
        this.verificationTokenHash = verificationTokenHash;
    }

    public @Nullable Instant getVerificationExpiresAt() {
        return verificationExpiresAt;
    }

    public void setVerificationExpiresAt(@Nullable Instant verificationExpiresAt) {
        this.verificationExpiresAt = verificationExpiresAt;
    }

    public @Nullable LocalDate getVerificationMailDate() {
        return verificationMailDate;
    }

    public void setVerificationMailDate(@Nullable LocalDate verificationMailDate) {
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

    public @Nullable LocalDate getLastSoftBounceDate() {
        return lastSoftBounceDate;
    }

    public void setLastSoftBounceDate(@Nullable LocalDate lastSoftBounceDate) {
        this.lastSoftBounceDate = lastSoftBounceDate;
    }

    public @Nullable Instant getActivatedAt() {
        return activatedAt;
    }

    public void setActivatedAt(@Nullable Instant activatedAt) {
        this.activatedAt = activatedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public @Nullable Long getWelcomeRunId() {
        return welcomeRunId;
    }

    public void setWelcomeRunId(@Nullable Long welcomeRunId) {
        this.welcomeRunId = welcomeRunId;
    }
}
