package com.gitjoop.core.view.admin;

public record AdminInquiryRowView(
        long id,
        String anchorId,
        String receivedAtLabel,
        String kindLabel,
        String content,
        boolean checked,
        String checkedLabel,
        String checkUrl) {}
