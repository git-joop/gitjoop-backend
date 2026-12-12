package com.gitjoop.mail.check;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;

public class IntegrationCheckStartupListener implements ApplicationListener<ApplicationReadyEvent> {

    private final IntegrationCheckService service;

    public IntegrationCheckStartupListener(IntegrationCheckService service) {
        this.service = service;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        service.checkOnStartup();
    }
}
