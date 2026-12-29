package com.gitjoop.core.inquiry;

import com.gitjoop.core.view.InquiryKind;
import jakarta.persistence.*;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "inquiry")
public class Inquiry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private @Nullable Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false)
    private InquiryKind kind;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "checked_at")
    private @Nullable Instant checkedAt;

    protected Inquiry() {}

    public Inquiry(InquiryKind kind, String content, Instant receivedAt) {
        this.kind = kind;
        this.content = content;
        this.receivedAt = receivedAt;
    }

    public @Nullable Long getId() {
        return id;
    }

    public InquiryKind getKind() {
        return kind;
    }

    public String getContent() {
        return content;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public @Nullable Instant getCheckedAt() {
        return checkedAt;
    }
}
