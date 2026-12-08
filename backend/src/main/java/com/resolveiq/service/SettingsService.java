package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.ConfigDtos.SettingResponse;
import com.resolveiq.entity.AppSetting;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.repository.AppSettingRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Numeric settings an administrator can tune at runtime. Defaults come from application.yml. */
@Service
@RequiredArgsConstructor
public class SettingsService {

    @Getter
    @RequiredArgsConstructor
    public enum Setting {
        DUPLICATE_SEMANTIC_THRESHOLD("duplicate.semantic-threshold", 0, 1),
        DUPLICATE_LEXICAL_THRESHOLD("duplicate.lexical-threshold", 0, 1),
        RAG_SEMANTIC_THRESHOLD("rag.semantic-threshold", 0, 1),
        RAG_LEXICAL_THRESHOLD("rag.lexical-threshold", 0, 1),
        SLA_WARNING_PERCENT("sla.warning-percent", 10, 99);

        private final String key;
        private final double min;
        private final double max;
    }

    private static final Duration CACHE = Duration.ofSeconds(30);

    private final AppSettingRepository repository;
    private final AppProperties properties;
    private final AuditService audit;
    private final Clock clock;
    private volatile Snapshot snapshot;

    private record Snapshot(Map<String, String> values, Instant loadedAt) {
    }

    /**
     * Read once per ticket in every list, so values are cached. Another instance notices a change after
     * {@link #CACHE} at the latest.
     */
    public double get(Setting setting) {
        Snapshot current = snapshot;
        if (current == null || current.loadedAt().plus(CACHE).isBefore(clock.instant())) {
            current = reload();
        }
        return Double.parseDouble(current.values().getOrDefault(setting.getKey(), defaultValue(setting)));
    }

    /** Deliberately not synchronised: waiting for a lock while holding a connection can exhaust the pool. */
    private Snapshot reload() {
        Snapshot fresh = new Snapshot(loadStored(), clock.instant());
        snapshot = fresh;
        return fresh;
    }

    private Map<String, String> loadStored() {
        return repository.findAll().stream()
                .collect(Collectors.toMap(AppSetting::getSettingKey, AppSetting::getSettingValue));
    }

    @Transactional(readOnly = true)
    public List<SettingResponse> list() {
        Map<String, String> stored = loadStored();
        return Arrays.stream(Setting.values())
                .map(s -> new SettingResponse(s.getKey(), stored.getOrDefault(s.getKey(), defaultValue(s)),
                        defaultValue(s), s.getMin(), s.getMax()))
                .toList();
    }

    @Transactional
    public List<SettingResponse> update(String key, String value, AuthenticatedUser actor) {
        Setting setting = Arrays.stream(Setting.values())
                .collect(Collectors.toMap(Setting::getKey, Function.identity())).get(key);
        if (setting == null) {
            throw ResourceNotFoundException.of("Setting", key);
        }
        double number;
        try {
            number = Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            throw new InvalidRequestException("The value must be a number");
        }
        // Written as a negated range check so that NaN is rejected too.
        if (!(number >= setting.getMin() && number <= setting.getMax())) {
            throw new InvalidRequestException(
                    "The value must be between %s and %s".formatted(setting.getMin(), setting.getMax()));
        }
        repository.save(new AppSetting(key, value.trim(), clock.instant()));
        audit.record(actor, "SETTING_UPDATED", "Setting", key, value.trim());
        // Clearing the cache before commit would let another thread reload the old value.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                snapshot = null;
            }
        });
        return list();
    }

    private String defaultValue(Setting setting) {
        String value = properties.settings().get(setting.getKey());
        if (value == null) {
            throw new IllegalStateException("Missing default for app.settings." + setting.getKey());
        }
        return value;
    }
}
