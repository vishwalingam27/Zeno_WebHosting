package com.zeno.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AuditServiceTest {

    @Test
    void replacesControlCharactersToPreventLogInjection() {
        assertThat(AuditService.safe("alice\r\nINFO fake log line")).isEqualTo("alice__INFO fake log line");
        assertThat(AuditService.safe("tab\there")).isEqualTo("tab_here");
    }

    @Test
    void handlesNullAndTruncatesLongValues() {
        assertThat(AuditService.safe(null)).isEqualTo("-");
        assertThat(AuditService.safe("x".repeat(200))).hasSize(80);
    }
}
