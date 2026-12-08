package com.resolveiq.ai;

import com.resolveiq.config.AppProperties;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Picks the configured provider from all implementations Spring discovered. */
@Component
public class AiProviderFactory {

    private final AiProvider primary;
    private final AiProvider fallback;

    public AiProviderFactory(List<AiProvider> providers, AppProperties properties) {
        Map<String, AiProvider> byName = providers.stream()
                .collect(Collectors.toMap(AiProvider::name, Function.identity()));
        this.primary = byName.get(properties.ai().provider());
        this.fallback = byName.get(RuleBasedAiProvider.NAME);
        if (primary == null) {
            throw new IllegalStateException("Unknown AI_PROVIDER '%s'. Available: %s"
                    .formatted(properties.ai().provider(), byName.keySet()));
        }
    }

    public AiProvider primary() {
        return primary;
    }

    public AiProvider fallback() {
        return fallback;
    }

    public boolean usesModel() {
        return primary != fallback;
    }
}
