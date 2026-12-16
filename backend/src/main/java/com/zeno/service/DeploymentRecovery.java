package com.zeno.service;

import com.zeno.storage.StorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Startup housekeeping: deployments that were still in progress when the
 * process stopped can never complete, so they are marked FAILED and leftover
 * staging directories are removed.
 */
@Component
public class DeploymentRecovery {

    private static final Logger log = LoggerFactory.getLogger(DeploymentRecovery.class);

    private final DeploymentStateService stateService;
    private final StorageService storageService;

    public DeploymentRecovery(DeploymentStateService stateService, StorageService storageService) {
        this.stateService = stateService;
        this.storageService = storageService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        int recovered = stateService.recoverInterrupted();
        storageService.cleanStaging();
        if (recovered > 0) {
            log.warn("Marked {} interrupted deployment(s) as FAILED", recovered);
        }
    }
}
